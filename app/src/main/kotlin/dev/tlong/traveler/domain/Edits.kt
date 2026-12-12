package dev.tlong.traveler.domain

import dev.tlong.traveler.model.APP_FIELDS
import dev.tlong.traveler.model.Activity
import dev.tlong.traveler.model.Booking
import dev.tlong.traveler.model.BOOKING_ONSITE
import dev.tlong.traveler.model.Commitment
import dev.tlong.traveler.model.Day
import dev.tlong.traveler.model.Duration
import dev.tlong.traveler.model.ItemStatus
import java.util.UUID
import dev.tlong.traveler.model.Link
import dev.tlong.traveler.model.Lodging
import dev.tlong.traveler.model.ORIGIN_USER
import dev.tlong.traveler.model.Place
import dev.tlong.traveler.model.PlanItem
import dev.tlong.traveler.model.Price
import dev.tlong.traveler.model.Slot
import dev.tlong.traveler.model.Trip
import dev.tlong.traveler.model.TripJson
import dev.tlong.traveler.model.Transfer
import kotlinx.serialization.json.jsonObject

/**
 * Every change the traveler can make, as a pure function from one trip to the next. The
 * session keeps the previous trip for undo, so nothing here needs to be reversible itself.
 *
 * Edits record provenance as they go: a field the traveler rewrote on an assistant's item is
 * added to that item's `userEdited`, and a day whose note or plan they changed records it too.
 * The exported file carries that to the next assistant, which is told not to overwrite it.
 */
object Edits {

    /** A stale edit cannot accidentally target the next visit after a reorder. */
    data class ItemRef(val date: String, val visitId: String)

    private fun Trip.updateDay(date: String, f: (Day) -> Day): Trip {
        val existing = day(date)
        val base = existing ?: Day(date = date, stayId = date.toDate()?.let { stayFor(it)?.id })
        val updated = f(base)
        val list = if (existing == null) (days + updated).sortedBy { it.date } else days.map { if (it.date == date) updated else it }
        return copy(days = list)
    }

    private fun Day.marked(field: String) = if (field in userEdited) this else copy(userEdited = userEdited + field)

    private fun Day.withPlan(plan: List<PlanItem>) = copy(plan = chronological(plan)).marked("plan")

    fun setDayNote(trip: Trip, date: String, note: String): Trip =
        trip.updateDay(date) { it.copy(note = note.ifBlank { null }).marked("note") }

    fun setDayKind(trip: Trip, date: String, kind: String): Trip =
        trip.updateDay(date) { it.copy(kind = kind).marked("kind") }

    /** Appends to the end of [slot], or inserts at [positionInSlot] among that slot's items. */
    fun place(
        trip: Trip, activityId: String, date: String, slot: Slot, time: String? = null, positionInSlot: Int? = null,
        durationMinutes: Int? = null, seriesId: String? = null,
    ): Trip = trip.updateDay(date) { day ->
        val visit = PlanItem(activityId, slot.key, time, id = UUID.randomUUID().toString(), durationMinutes = durationMinutes, seriesId = seriesId)
        day.withPlan(insertInSlot(day.plan, visit, positionInSlot))
    }

    /** Expand a finite selection once. Each repeat remains an ordinary, independent visit. */
    fun schedule(
        trip: Trip, activityId: String, dates: List<String>, slot: Slot, time: String?, durationMinutes: Int?,
        from: ItemRef? = null, following: Boolean = false,
    ): Trip {
        if (trip.activity(activityId) == null || (durationMinutes != null && durationMinutes !in 1..1440)) return trip
        val targets = dates.distinct()
        if (targets.isEmpty() || targets.any { it !in trip.startDate..trip.endDate }) return trip
        if (from != null) {
            val original = trip.visit(from.visitId) ?: return trip
            if (original.date != from.date || original.item.activityId != activityId || trip.reservation(from.visitId)?.isBooked == true) return trip
            val moved = move(trip, from, targets.first(), slot, time)
            val edited = updateItem(moved, ItemRef(targets.first(), from.visitId)) { it.copy(durationMinutes = durationMinutes) }
            if (!following || original.item.seriesId == null || targets.first() != from.date) return edited
            return trip.followingVisits(original).fold(edited) { t, v ->
                val length = if (original.item.durationMinutes == durationMinutes) v.item.durationMinutes else durationMinutes
                schedule(t, activityId, listOf(v.date), slot, time, length, ItemRef(v.date, v.item.id))
            }
        }
        val series = if (targets.size > 1) UUID.randomUUID().toString() else null
        return targets.fold(trip) { t, day -> place(t, activityId, day, slot, time, durationMinutes = durationMinutes, seriesId = series) }
    }

    fun remove(trip: Trip, ref: ItemRef): Trip {
        if (trip.reservation(ref.visitId)?.isBooked == true || trip.day(ref.date)?.plan?.none { it.id == ref.visitId } != false) return trip
        val removed = trip.updateDay(ref.date) { day -> day.withPlan(day.plan.filterNot { it.id == ref.visitId }) }
        return removed.copy(commitments = removed.commitments.map {
            if (it.visitId == ref.visitId) it.copy(visitId = null, activityId = null) else it
        })
    }

    fun move(trip: Trip, from: ItemRef, toDate: String, toSlot: Slot, time: String? = null, positionInSlot: Int? = null): Trip {
        if (trip.reservation(from.visitId)?.isBooked == true) return trip
        val item = trip.day(from.date)?.plan?.find { it.id == from.visitId } ?: return trip
        val moved = item.copy(slot = toSlot.key, time = time)
        val result = if (from.date == toDate && positionInSlot == null && item.slot == moved.slot) {
            updateItem(trip, from) { moved }
        } else {
            trip.updateDay(from.date) { day -> day.withPlan(day.plan.filterNot { it.id == item.id }) }
                .updateDay(toDate) { day -> day.withPlan(insertInSlot(day.plan, moved, positionInSlot)) }
        }
        val pending = trip.reservation(item.id) ?: return result
        return updateBooking(result, pending.id) {
            it.copy(date = toDate, start = time, end = it.end.takeIf { pending.start == time })
        }
    }

    /** Replaces a day's plan wholesale — what a drag gesture produces when it lets go. */
    fun setPlan(trip: Trip, date: String, plan: List<PlanItem>): Trip =
        trip.updateDay(date) { it.withPlan(plan) }

    fun setStatus(trip: Trip, ref: ItemRef, status: ItemStatus): Trip = updateItem(trip, ref) {
        it.copy(status = if (status == ItemStatus.PROPOSED) null else status.key)
    }

    fun setTime(trip: Trip, ref: ItemRef, time: String?): Trip {
        val item = trip.visit(ref.visitId)?.item ?: return trip
        val slot = time?.toTime()?.let(::slotForTime) ?: Slot.of(item.slot)
        return move(trip, ref, ref.date, slot, time)
    }

    private fun updateItem(trip: Trip, ref: ItemRef, f: (PlanItem) -> PlanItem): Trip {
        if (trip.day(ref.date)?.plan?.none { it.id == ref.visitId } != false) return trip
        return trip.updateDay(ref.date) { day ->
            day.withPlan(day.plan.map { item -> if (item.id == ref.visitId) f(item) else item })
        }
    }

    /**
     * Slot order, and within a slot the fixed-time items first in time order, then the rest in
     * the traveler's order. A timed item's place follows from its time, so dragging cannot
     * contradict it.
     */
    fun chronological(plan: List<PlanItem>): List<PlanItem> = Slot.entries.flatMap { s ->
        val (timed, open) = plan.filter { Slot.of(it.slot) == s }.partition { it.time != null }
        timed.sortedBy { it.time } + open
    }

    /** Inserts keeping items grouped by slot in the canonical slot order. */
    fun insertInSlot(plan: List<PlanItem>, item: PlanItem, positionInSlot: Int?): List<PlanItem> {
        val bySlot = Slot.entries.associateWith { s -> plan.filter { Slot.of(it.slot) == s }.toMutableList() }
        val target = bySlot.getValue(Slot.of(item.slot))
        val at = positionInSlot?.coerceIn(0, target.size) ?: target.size
        target.add(at, item)
        return Slot.entries.flatMap { bySlot.getValue(it) }
    }


    fun newActivityId(trip: Trip, name: String): String = uniqueId(name, "entry", trip.activities.map { it.id }.toSet())

    private fun uniqueId(name: String, fallback: String, taken: Set<String>): String {
        val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(32).ifEmpty { fallback }
        var id = "my-$slug"
        var n = 2
        while (id in taken) id = "my-$slug-${n++}"
        return id
    }

    /** A personal entry: only a title is needed. Returns the trip and the new id. */
    fun addCustom(
        trip: Trip, stayId: String, name: String, note: String? = null, placeQuery: String? = null, tag: String? = null,
    ): Pair<Trip, String> {
        val id = newActivityId(trip, name)
        val activity = Activity(
            id = id, stayId = stayId, name = name.trim(), tag = tag, origin = ORIGIN_USER,
            userNote = note?.ifBlank { null }, place = placeQuery?.ifBlank { null }?.let { Place(query = it) },
        )
        return trip.copy(activities = trip.activities + activity) to id
    }


    /** An explicit visit always wins. A stand-alone booking may reuse one unambiguous visit on that date. */
    private fun Trip.bookingVisit(activityId: String?, date: String, visitId: String?): String? {
        if (activityId == null) return null
        if (visitId != null) return visitId
        return day(date)?.plan?.singleOrNull { it.activityId == activityId && reservation(it.id) == null }?.id
            ?: UUID.randomUUID().toString()
    }

    fun addBooking(
        trip: Trip, date: String, title: String, start: String?, end: String?, ref: String?, notes: String?, activityId: String?,
        url: String? = null, price: Price? = null, visitId: String? = null,
    ): Pair<Trip, String> {
        val id = uniqueId(title, "booking", trip.commitments.map { it.id }.toSet())
        val target = trip.bookingVisit(activityId, date, visitId)
        if (target != null && (trip.reservation(target) != null || trip.visit(target)?.item?.let { it.activityId != activityId } == true)) {
            return trip to id
        }
        val c = Commitment(
            id = id, title = title.trim(), date = date, start = start, end = end, kind = "booking", booked = true,
            stayId = date.toDate()?.let { trip.stayFor(it)?.id }, ref = ref?.ifBlank { null }, notes = notes?.ifBlank { null },
            activityId = activityId, visitId = target, origin = ORIGIN_USER, url = url?.ifBlank { null }, price = price,
        )
        return scheduleBooked(trip.copy(commitments = trip.commitments + c), c) to id
    }

    fun updateBooking(trip: Trip, id: String, f: (Commitment) -> Commitment): Trip {
        val old = trip.commitments.firstOrNull { it.id == id } ?: return trip
        var c = f(old)
        if (c.activityId != old.activityId) c = c.copy(visitId = trip.bookingVisit(c.activityId, c.date, null))
        if (c.date != old.date) c = c.copy(stayId = c.date.toDate()?.let { trip.stayFor(it)?.id })
        if (c.origin != ORIGIN_USER) {
            val before = TripJson.compact.encodeToJsonElement(Commitment.serializer(), old).jsonObject
            val after = TripJson.compact.encodeToJsonElement(Commitment.serializer(), c).jsonObject
            c = c.copy(userEdited = (c.userEdited + (before.keys + after.keys).filter { it !in APP_FIELDS && before[it] != after[it] }).distinct())
        }
        val updated = trip.copy(commitments = trip.commitments.map { if (it.id == id) c else it })
        return if (c.visitId != old.visitId || c.date != old.date || c.start != old.start) scheduleBooked(updated, c) else updated
    }

    /** Reconcile visits after a merge without disturbing other occurrences of the same activity. */
    fun keepBookingsScheduled(trip: Trip): Trip = trip.commitments.fold(trip) { t, c ->
        val visit = c.visitId?.let(t::visit)
        if (c.visitId == null || (visit?.date == c.date && visit.item.activityId == c.activityId)) t else scheduleBooked(t, c)
    }

    fun deleteBooking(trip: Trip, id: String): Trip = trip.copy(commitments = trip.commitments.filter { it.id != id })

    fun deleteTransfer(trip: Trip, id: String): Trip = trip.copy(transfers = trip.transfers.filter { it.id != id })

    /** Takes [b] off the trip: a booking record, a transfer, or an activity with its booking. Lodging is never deleted. */
    fun deleteBookable(trip: Trip, b: Bookable): Trip = when (b.kind) {
        Bookable.Kind.BOOKING -> b.record?.let { deleteBooking(trip, it.id) } ?: trip
        Bookable.Kind.TRANSFER -> deleteTransfer(trip, b.id)
        Bookable.Kind.ACTIVITY -> b.record?.let { deleteBooking(trip, it.id) } ?: trip
        Bookable.Kind.LODGING -> trip
    }

    private fun scheduleBooked(trip: Trip, c: Commitment): Trip {
        val activityId = c.activityId ?: return trip
        val visitId = c.visitId ?: return trip
        val previous = trip.visit(visitId)
        val slot = c.start?.toTime()?.let(::slotForTime)?.key ?: previous?.item?.slot ?: Slot.ALLDAY.key
        val visit = previous?.item?.copy(activityId = activityId, slot = slot, time = c.start)
            ?: PlanItem(activityId, slot, time = c.start, id = visitId)
        val moved = if (previous == null || previous.date == c.date) trip else trip.updateDay(previous.date) { d ->
            d.withPlan(d.plan.filterNot { it.id == visitId })
        }
        return moved.updateDay(c.date) { day ->
            val plan = if (previous?.date == c.date) day.plan.map { if (it.id == visitId) visit else it } else day.plan + visit
            day.withPlan(plan)
        }
    }

    /**
     * Applies [f] to one activity. On an assistant's activity every content field that changed
     * is recorded in `userEdited`; a personal entry is the traveler's throughout, so needs none.
     */
    fun updateActivity(trip: Trip, id: String, f: (Activity) -> Activity): Trip = trip.copy(activities = trip.activities.map { a ->
        if (a.id != id) return@map a
        val b = f(a)
        if (b.isCustom) return@map b
        val before = TripJson.compact.encodeToJsonElement(Activity.serializer(), a).jsonObject
        val after = TripJson.compact.encodeToJsonElement(Activity.serializer(), b).jsonObject
        val changed = (before.keys + after.keys).filter { it !in APP_FIELDS && before[it] != after[it] }
        b.copy(userEdited = (b.userEdited + changed).distinct())
    })

    /** Reserve ahead (on Bookings) or buy at the door ([BOOKING_ONSITE], off Bookings); the price and advice stay. */
    /** How long it takes, as the traveler's own edit; a range's upper end below it goes. */
    fun setDuration(trip: Trip, id: String, minutes: Int): Trip = updateActivity(trip, id) { a ->
        val d = a.duration ?: Duration()
        a.copy(duration = d.copy(minutes = minutes, maxMinutes = d.maxMinutes?.takeIf { it > minutes }))
    }

    fun setNeedsReservation(trip: Trip, id: String, needed: Boolean): Trip = updateActivity(trip, id) { a ->
        a.copy(booking = (a.booking ?: Booking()).copy(status = if (needed) "needed" else BOOKING_ONSITE))
    }

    fun setUserNote(trip: Trip, id: String, note: String): Trip =
        trip.copy(activities = trip.activities.map { if (it.id == id) it.copy(userNote = note.ifBlank { null }) else it })

    /** [status] is USER_WONT_DO or null to clear it. */
    fun setUserStatus(trip: Trip, id: String, status: String?): Trip = setUserStatus(trip, setOf(id), status)

    fun setUserStatus(trip: Trip, ids: Set<String>, status: String?): Trip =
        trip.copy(activities = trip.activities.map { if (it.id in ids) it.copy(userStatus = status) else it })

    /** A repeated activity stays in the to-do filter while it has a pending visit. */
    fun doneIds(trip: Trip): Set<String> = trip.days.flatMap { it.plan }.groupBy { it.activityId }
        .filterValues { visits -> visits.any { it.status == "done" } && visits.none { ItemStatus.of(it.status) == ItemStatus.PROPOSED } }.keys

    /** Deletes the activity itself — every placement of it goes too. Distinct from returning it to the pool. */
    fun deleteActivity(trip: Trip, id: String): Trip = deleteActivities(trip, setOf(id))

    fun deleteActivities(trip: Trip, ids: Set<String>): Trip = trip.copy(
        activities = trip.activities.filterNot { it.id in ids },
        days = trip.days.map { d -> if (d.plan.any { it.activityId in ids }) d.withPlan(d.plan.filterNot { it.activityId in ids }) else d },
        commitments = trip.commitments.map { if (it.activityId in ids) it.copy(activityId = null, visitId = null) else it },
    )


    fun rename(trip: Trip, title: String): Trip =
        trip.copy(title = title.trim(), userEdited = (trip.userEdited + "title").distinct())

    /** Replaces [old] with [new]: no [old] adds a link, no [new] deletes it. */
    fun setLink(trip: Trip, old: Link?, new: Link?): Trip {
        val links = if (old == null) trip.links + listOfNotNull(new) else trip.links.mapNotNull { if (it == old) new else it }
        return trip.copy(links = links, userEdited = (trip.userEdited + "links").distinct())
    }

    /** What the traveler records on booking lodging or a transfer; [start]/[end] are check-in or depart/arrive. */
    data class Booked(val name: String?, val ref: String?, val url: String?, val price: Price?, val notes: String?, val start: String?, val end: String?, val address: String? = null)

    fun markBooked(trip: Trip, b: Bookable, d: Booked): Trip = when (b.kind) {
        Bookable.Kind.LODGING -> updateLodging(trip, b.id) {
            // A changed address replaces the place, so stale coordinates never point somewhere else.
            val place = if (d.address == (it.place?.address ?: it.place?.query)) it.place else d.address?.let { a -> Place(address = a, query = a) }
            it.copy(status = "booked", name = d.name ?: it.name, ref = d.ref, url = d.url, price = d.price, notes = d.notes, checkIn = d.start, place = place)
        }
        Bookable.Kind.TRANSFER -> updateTransfer(trip, b.id) {
            it.copy(depart = d.start, arrive = d.end, booking = (it.booking ?: Booking()).copy(status = "booked", ref = d.ref, url = d.url, price = d.price))
        }
        // Suggestions and bookings are booked through a commitment (addBooking/updateBooking), which also schedules them.
        Bookable.Kind.ACTIVITY, Bookable.Kind.BOOKING -> b.record?.let { c -> updateBooking(trip, c.id) { it.copy(booked = true) } } ?: trip
    }

    fun markNotBooked(trip: Trip, b: Bookable): Trip = when (b.kind) {
        Bookable.Kind.LODGING -> updateLodging(trip, b.id) { it.copy(status = if (it.name != null) "tentative" else null) }
        Bookable.Kind.TRANSFER -> updateTransfer(trip, b.id) { it.copy(booking = (it.booking ?: Booking()).copy(status = "needed")) }
        Bookable.Kind.ACTIVITY, Bookable.Kind.BOOKING -> b.record?.let { c -> updateBooking(trip, c.id) { it.copy(booked = false) } } ?: trip
    }.let { t -> t.copy(planning = t.planning.map { if (it.id == b.key) it.copy(status = "research") else it }) }

    private fun updateTransfer(trip: Trip, id: String, f: (Transfer) -> Transfer): Trip =
        trip.copy(transfers = trip.transfers.map { if (it.id == id) f(it) else it })

    private fun updateLodging(trip: Trip, stayId: String, f: (Lodging) -> Lodging): Trip = trip.copy(stays = trip.stays.map {
        if (it.id == stayId) it.copy(lodging = f(it.lodging ?: Lodging()), userEdited = (it.userEdited + "lodging").distinct()) else it
    })
}

/** Where an activity is placed, for "already scheduled" badges. */
data class Placement(val date: String, val item: PlanItem)

fun Trip.placementsOf(activityId: String): List<Placement> = days.flatMap { d ->
    d.plan.mapNotNull { item -> if (item.activityId == activityId) Placement(d.date, item) else null }
}

fun Trip.scheduledIds(): Set<String> = days.flatMapTo(mutableSetOf()) { d -> d.plan.map { it.activityId } }

fun Trip.activity(id: String): Activity? = activities.firstOrNull { it.id == id }


fun Trip.visit(id: String): Placement? = days.firstNotNullOfOrNull { day ->
    day.plan.firstOrNull { it.id == id }?.let { Placement(day.date, it) }
}

fun Trip.reservation(visitId: String): Commitment? = commitments.firstOrNull { it.visitId == visitId }

/** Series edits never overwrite reservations, earlier dates or a finished visit. */
fun Trip.followingVisits(source: Placement): List<Placement> {
    val series = source.item.seriesId ?: return emptyList()
    return placementsOf(source.item.activityId).filter {
        it.item.seriesId == series && it.date > source.date &&
            ItemStatus.of(it.item.status) == ItemStatus.PROPOSED && reservation(it.item.id)?.isBooked != true
    }
}
