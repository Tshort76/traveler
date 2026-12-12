package dev.tlong.traveler.domain

import dev.tlong.traveler.model.Activity
import dev.tlong.traveler.model.ActivityFile
import dev.tlong.traveler.model.ItemStatus
import dev.tlong.traveler.model.PlanItem
import dev.tlong.traveler.model.Stay
import dev.tlong.traveler.model.Trip
import java.text.Normalizer
import java.time.LocalDate

/** Resolve each idea to a stay, then apply only the visit changes selected in the preview. */
object ActivityImport {

    data class Skip(val name: String, val reason: String)

    /** Capture exactly which visits can be removed so an edit after preview cannot broaden the scope. */
    data class DayChange(
        val date: String,
        val items: List<PlanItem>,
        val removeIds: Set<String> = emptySet(),
        val movedFrom: Map<String, String> = emptyMap(),
    ) {
        fun selected(excludeActivities: Set<String>): DayChange? {
            val selected = items.filter { it.activityId !in excludeActivities }
            if (items.isNotEmpty() && selected.isEmpty()) return null
            return copy(items = selected, movedFrom = movedFrom.filterKeys { id -> selected.any { it.id == id } })
        }
    }

    /** [add] carry the stay they join; [unmatched] are the file's ids whose stay fit none and went to the fallback. */
    data class Plan(val add: List<Activity>, val unmatched: Set<String>, val skipped: List<Skip>, val days: List<DayChange> = emptyList())

    /** A patch never breaks a commitment link or rewrites a completed or personal visit. */
    fun keeps(trip: Trip, item: PlanItem): Boolean =
        ItemStatus.of(item.status) == ItemStatus.DONE || trip.activity(item.activityId)?.isCustom == true ||
            trip.commitments.any { it.visitId == item.id }

    /** Apply moves and replacements together, so exchanging visits between dates is order-independent. */
    fun applyDays(trip: Trip, days: List<DayChange>): Trip {
        val changes = days.associateBy { it.date }
        val destination = days.flatMap { d -> d.items.map { it.id to d.date } }.toMap()
        val protectedIds = trip.days.flatMap { it.plan }.filter { keeps(trip, it) }.map { it.id }.toSet()
        return trip.days.fold(trip) { t, day ->
            val change = changes[day.date]
            val pending = change?.items.orEmpty().filterNot { it.id in protectedIds }.associateBy { it.id }.toMutableMap()
            val kept = day.plan.mapNotNull { item ->
                when {
                    item.id in protectedIds -> item
                    item.id in change?.removeIds.orEmpty() -> null
                    item.id in destination && destination[item.id] != day.date -> null
                    else -> pending.remove(item.id) ?: item
                }
            }
            val next = kept + pending.values
            if (next == day.plan) t else Edits.setPlan(t, day.date, next)
        }
    }

    /** Lowercase, no accents, words joined by hyphens: "Puerto Iguazú" → "puerto-iguazu". */
    fun slug(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        .lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')

    /**
     * The stay [hint] names: its id, or a slug of its name or of the start of its name. A city
     * visited twice matches its current or next visit.
     */
    fun stayFor(trip: Trip, hint: String, today: LocalDate): Stay? {
        trip.stays.firstOrNull { it.id == hint }?.let { return it }
        val h = slug(hint).ifEmpty { return null }
        val exact = trip.stays.filter { slug(it.name) == h }
        val found = exact.ifEmpty { trip.stays.filter { s -> slug(s.name).let { it.startsWith("$h-") } || s.id.startsWith(h) } }
        return found.firstOrNull { it.departDate >= today } ?: found.firstOrNull()
    }

    /** Under way first, then upcoming by start date, then the rest, most recent first. */
    fun ordered(trips: List<Trip>, today: LocalDate): List<Trip> = trips.sortedWith(
        compareBy<Trip> { if (today in it.start..it.end) 0 else if (it.start > today) 1 else 2 }
            .thenBy { if (it.start > today) it.start.toEpochDay() else -it.start.toEpochDay() },
    )

    /** The trip the file names, else the one most of its activities' stays fit, else the first of [ordered]. */
    fun pickTrip(file: ActivityFile, trips: List<Trip>, today: LocalDate): Trip? {
        val list = ordered(trips, today)
        list.firstOrNull { it.id == file.tripId }?.let { return it }
        return list.maxByOrNull { t -> file.activities.count { stayFor(t, it.stayId, today) != null } }
    }

    /** The stay an unmatched activity defaults to: the current or next stay, else the last. */
    fun defaultStay(trip: Trip, today: LocalDate): Stay? =
        trip.stays.firstOrNull { it.departDate > today && it.nights > 0 } ?: trip.stays.lastOrNull()

    fun plan(trip: Trip, file: ActivityFile, fallbackStayId: String?, today: LocalDate): Plan {
        val ids = trip.activities.map { it.id }.toMutableSet()
        val named = trip.activities.associate { (it.stayId to slug(it.name)) to it.id }.toMutableMap()
        // The file's id → the trip's: a new id for one added, the existing one for a duplicate.
        val idOf = mutableMapOf<String, String>()
        val add = mutableListOf<Activity>()
        val unmatched = mutableSetOf<String>()
        val skipped = mutableListOf<Skip>()
        for (a in file.activities) {
            val matched = stayFor(trip, a.stayId, today)
            val stay = matched ?: trip.stay(fallbackStayId)
            if (stay == null) { skipped += Skip(a.name, "no stay to add it to"); continue }
            if (matched == null) unmatched += a.id
            named[stay.id to slug(a.name)]?.let { existing ->
                idOf[a.id] = existing
                skipped += Skip(a.name, "already in ${stay.name}")
                continue
            }
            var id = a.id
            var n = 2
            while (id in ids) id = "${a.id}-${n++}"
            ids += id
            idOf[a.id] = id
            named[stay.id to slug(a.name)] = id
            // A suggestion like any other: the app's own fields start empty.
            add += a.copy(id = id, stayId = stay.id, origin = null, userEdited = emptyList(), userNote = null, userStatus = null)
        }
        // References to existing ideas need no duplicate activity in the patch.
        val supplied = file.activities.map { it.id }.toSet()
        trip.activities.filterNot { it.id in supplied }.forEach { idOf[it.id] = it.id }
        val visits = trip.days.flatMap { d -> d.plan.map { item -> Placement(d.date, item) } }.associateBy { it.item.id }
        val days = file.days.mapNotNull { d ->
            val current = trip.day(d.date)
            if (current == null || d.date !in trip.startDate..trip.endDate) {
                skipped += Skip(d.date, "not a day of this trip")
                return@mapNotNull null
            }
            if (file.tripId != null && file.tripId != trip.id) {
                skipped += Skip(d.date, "this plan names a different trip")
                return@mapNotNull null
            }
            val replace = d.mode == "replace"
            val moved = mutableMapOf<String, String>()
            val items = mutableListOf<PlanItem>()
            var invalid = false
            for (item in d.plan) {
                val activityId = idOf[item.activityId]
                val prior = visits[item.id]
                val old = prior?.item
                val reason = when {
                    activityId == null -> "unknown activity ${item.activityId}"
                    old != null && old.activityId != activityId -> "visit id belongs to another activity"
                    replace && prior != null && (prior.date != d.date || (d.replaceSlot != null && prior.item.slot != d.replaceSlot)) ->
                        "visit outside the replacement scope"
                    else -> null
                }
                if (reason != null) {
                    skipped += Skip(item.id, reason)
                    invalid = true
                    continue
                }
                if (old != null && keeps(trip, old)) {
                    skipped += Skip(item.id, "kept your visit")
                    continue
                }
                if (prior != null && prior.date != d.date) moved[item.id] = prior.date
                items += item.copy(
                    activityId = requireNotNull(activityId), status = old?.status,
                    note = item.note ?: old?.note, seriesId = item.seriesId ?: old?.seriesId,
                    durationMinutes = item.durationMinutes ?: old?.durationMinutes,
                )
            }
            if (replace && invalid) {
                skipped += Skip(d.date, "incomplete replacement")
                return@mapNotNull null
            }
            val remove = if (!replace) emptySet() else current.plan.filter {
                (d.replaceSlot == null || it.slot == d.replaceSlot) && !keeps(trip, it)
            }.map { it.id }.toSet()
            DayChange(d.date, items, remove, moved).takeIf { items.isNotEmpty() || remove.isNotEmpty() }
        }
        return Plan(add, unmatched, skipped, days)
    }
}
