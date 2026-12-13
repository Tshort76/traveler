package dev.tlong.traveler.model

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import java.time.LocalDate
import java.time.ZoneId

/**
 * Reads a trip file and says, in plain words, whether it can be imported. The checks mirror
 * tools/validate_trip.py: errors block the import, warnings are shown on the preview.
 * Both run against the same fixtures in schema/ (TripReaderTest).
 */
data class ReadResult(
    val trip: Trip?,
    val errors: List<String>,
    val warnings: List<String>,
    /** What `validate_trip.py --complete` would also reject: for the assistant to fix, not blocking. */
    val forAssistant: List<String> = emptyList(),
    val stamp: Stamp.Check = Stamp.Check.NONE,
) {
    val ok get() = trip != null && errors.isEmpty()
}

/** [ReadResult] for a `traveler-activities` file. */
data class ActivitiesRead(
    val file: ActivityFile?,
    val errors: List<String>,
    val warnings: List<String>,
    val forAssistant: List<String> = emptyList(),
    val stamp: Stamp.Check = Stamp.Check.NONE,
) {
    val ok get() = file != null && errors.isEmpty()
}

object TripReader {

    fun read(text: String): ReadResult {
        // JsonDecodingException is both a SerializationException and an IllegalArgumentException.
        val element = try {
            TripJson.reader.parseToJsonElement(TripJson.extractJson(text))
        } catch (e: SerializationException) {
            return fail("This is not a readable trip file: the JSON is broken (${e.message?.lineSequence()?.first()}).")
        }
        if (element !is JsonObject) return fail("This file holds JSON, but not a trip: expected one object.")
        if (element["format"] != JsonPrimitive(TRIP_FORMAT)) {
            return fail("This is not a Traveler trip (format must be \"$TRIP_FORMAT\").")
        }
        versionError(element, TRIP_FORMAT_VERSION)?.let { return fail(it) }
        // The decoder's own message for a malformed price says only "$.price", not which one.
        badPrices(element).takeIf { it.isNotEmpty() }?.let { return ReadResult(null, it, emptyList()) }
        val trip = try {
            TripJson.fromElement(element)
        } catch (e: SerializationException) {
            return fail(TripJson.plainError(e))
        } catch (e: IllegalArgumentException) {
            return fail(e.message ?: "The trip could not be read.")
        }
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        check(trip, errors, warnings)
        return ReadResult(trip, errors, warnings, Completeness.problems(trip, TripJson.unknownFields(element)), Stamp.check(element))
    }

    /** Reads a `traveler-activities` file with the same checks an activity gets in a trip, except its stay. */
    fun readActivities(text: String): ActivitiesRead {
        val element = try {
            TripJson.reader.parseToJsonElement(TripJson.extractJson(text))
        } catch (e: SerializationException) {
            return ActivitiesRead(null, listOf("This is not a readable activities file: the JSON is broken (${e.message?.lineSequence()?.first()})."), emptyList())
        }
        if (element !is JsonObject) return ActivitiesRead(null, listOf("This file holds JSON, but not activities: expected one object."), emptyList())
        if (element["format"] != JsonPrimitive(ACTIVITIES_FORMAT)) {
            return ActivitiesRead(null, listOf("Expected a Traveler activities file."), emptyList())
        }
        versionError(element, ACTIVITIES_FORMAT_VERSION)?.let { return ActivitiesRead(null, listOf(it), emptyList()) }
        badPrices(element).takeIf { it.isNotEmpty() }?.let { return ActivitiesRead(null, it, emptyList()) }
        val file = try {
            TripJson.reader.decodeFromJsonElement(ActivityFile.serializer(), element)
        } catch (e: SerializationException) {
            return ActivitiesRead(null, listOf(TripJson.plainError(e)), emptyList())
        } catch (e: IllegalArgumentException) {
            return ActivitiesRead(null, listOf(e.message ?: "The activities could not be read."), emptyList())
        }
        val errors = mutableListOf<String>()
        if (file.activities.isEmpty() && file.days.isEmpty()) errors += "Include activities or day plans."
        unique(file.activities.map { it.id }, "activities", errors)
        checkActivities(file.activities, null, errors)
        unique(file.days.flatMap { d -> d.plan.map { it.id } }, "visits", errors)
        val dates = mutableSetOf<String>()
        file.days.forEachIndexed { i, day ->
            val where = "days[$i] (${day.date})"
            date(day.date, "$where.date", errors)
            if (!dates.add(day.date)) errors += "$where: a second entry for the same date"
            enum(day.mode, listOf("upsert", "replace"), "$where.mode", errors)
            day.replaceSlot?.let { slot ->
                enum(slot, Vocab.slots, "$where.replaceSlot", errors)
                if (day.mode != "replace") errors += "$where.replaceSlot: requires replace mode"
                if (day.plan.any { it.slot != slot }) errors += "$where: visits must match replaceSlot"
            }
            // The activity may already be in the destination trip.
            checkPlan(day.plan, null, where, errors)
        }
        // The trip-level strict checks, run on the activities alone; with no stays, only the activity ones apply.
        val alone = Trip(id = file.tripId ?: "activities", title = "", startDate = "", endDate = "", activities = file.activities)
        val unknown = TripJson.unknownFields(element, ActivityFile.serializer().descriptor)
        return ActivitiesRead(file, errors, emptyList(), Completeness.problems(alone, unknown), Stamp.check(element))
    }

    internal fun versionError(element: JsonObject, expected: Int): String? {
        val version = element["formatVersion"]
        if (version == JsonPrimitive(expected)) return null
        val found = (version as? JsonPrimitive)?.content?.toIntOrNull()
        return when {
            found == null -> "Missing or invalid formatVersion. Expected $expected."
            found > expected -> "This file uses format version $found. Update Traveler to read it."
            else -> "This file needs format version $expected. Ask for a new file in that format."
        }
    }

    private fun fail(msg: String) = ReadResult(null, listOf(msg), emptyList())

    /** Every price that can't be read, named by where it is: "stays[0] (bsas).lodging.price: …". */
    private fun badPrices(e: JsonElement, path: String = ""): List<String> = when (e) {
        is JsonObject -> e.entries.flatMap { (k, v) ->
            val where = if (path.isEmpty()) k else "$path.$k"
            if (k == "price") listOfNotNull(priceProblem(v)?.let { "$where: $it" }) else badPrices(v, where)
        }
        is JsonArray -> e.flatMapIndexed { i, v ->
            badPrices(v, "$path[$i]" + ((v as? JsonObject)?.get("id") as? JsonPrimitive)?.let { " (${it.content})" }.orEmpty())
        }
        else -> emptyList()
    }

    private fun priceProblem(v: JsonElement): String? = when {
        v is JsonNull -> null
        v !is JsonObject -> "must be an object {amount, max?, currency?, note?}; got $v"
        (v["amount"] as? JsonPrimitive)?.doubleOrNull == null -> "missing required field 'amount' (a number); got $v"
        else -> null
    }

    fun check(trip: Trip, errors: MutableList<String>, warnings: MutableList<String>) {
        val start = date(trip.startDate, "startDate", errors)
        val end = date(trip.endDate, "endDate", errors)
        if (start != null && end != null && end < start) errors += "endDate is before startDate"
        trip.travelers?.let { if (it < 1) errors += "travelers: must be 1 or more; got $it" }
        if (trip.title.isBlank()) errors += "title is empty"
        if (trip.stays.isEmpty()) errors += "the trip has no stays"
        fun inTrip(d: LocalDate?) = d == null || start == null || end == null || d in start..end

        val stayIds = unique(trip.stays.map { it.id }, "stays", errors)
        unique(trip.transfers.map { it.id }, "transfers", errors)
        val activityIds = unique(trip.activities.map { it.id }, "activities", errors)
        unique(trip.commitments.map { it.id }, "commitments", errors)
        unique(trip.planning.map { it.id }, "planning", errors)
        trip.planning.forEachIndexed { i, p ->
            if (!Regex("^(lodging|transfer|activity|visit|commitment):.+$").matches(p.id)) errors += "planning[$i].id: expected a bookable key"
            if (p.type !in setOf("lodging", "flight", "transfer", "event")) errors += "planning[$i].type: invalid type"
            if (p.status !in setOf("research", "ready", "resolved")) errors += "planning[$i].status: invalid status"
            if (p.stayId != null && p.stayId !in stayIds) errors += "planning[$i].stayId: unknown stay"
            if (p.journey != null && p.journey !in setOf("departure", "arrival")) errors += "planning[$i].journey: invalid journey"
        }

        var previousArrive: LocalDate? = null
        trip.stays.forEachIndexed { i, s ->
            val where = "stays[$i] (${s.id})"
            val a = date(s.arrive, "$where.arrive", errors)
            val d = date(s.depart, "$where.depart", errors)
            if (a != null && d != null) {
                if (d < a) errors += "$where: depart is before arrive"
                if (!inTrip(a) || !inTrip(d)) warnings += "$where: dates fall outside the trip's dates"
                if (previousArrive != null && a < previousArrive) warnings += "$where: stays should be listed in visit order"
                previousArrive = a
            }
            if (s.timezone == null) warnings += "$where: no timezone — times are shown in the phone's zone"
            else zone(s.timezone, where, errors)
            s.workRhythm?.let { w ->
                w.timezone?.let { zone(it, "$where.workRhythm", errors) }
                time(w.start, "$where.workRhythm.start", errors); time(w.end, "$where.workRhythm.end", errors)
                w.days.forEach { enum(it, Vocab.weekdays, "$where.workRhythm.days", errors) }
            }
            if (s.place?.hasCoordinates != true) warnings += "$where: no coordinates — not shown on the trip map"
            s.lodging?.status?.let { enum(it, Vocab.lodgingStatuses, "$where.lodging.status", errors) }
            price(s.lodging?.price, "$where.lodging.price", errors, lodging = true)
            s.lodging?.priority?.let { priority(it, "$where.lodging.priority", errors) }
            s.lodging?.bookDaysBefore?.let { lead(it, "$where.lodging.bookDaysBefore", errors) }
            s.lodging?.searched?.let { date(it, "$where.lodging.searched", errors) }
            s.lodging?.options?.forEachIndexed { j, o -> price(o.price, "$where.lodging.options[$j].price", errors, lodging = true) }
            checkPlace(s.place, where, errors)
        }
        trip.transfers.forEachIndexed { i, t ->
            val where = "transfers[$i] (${t.id})"
            if (t.from !in stayIds) errors += "$where: unknown stay '${t.from}'"
            if (t.to !in stayIds) errors += "$where: unknown stay '${t.to}'"
            date(t.date, "$where.date", errors)
            t.mode?.let { enum(it, Vocab.transferModes, "$where.mode", errors) }
            t.depart?.let { time(it, "$where.depart", errors) }
            t.arrive?.let { time(it, "$where.arrive", errors) }
            t.booking?.status?.let { enum(it, Vocab.bookingStatuses, "$where.booking.status", errors) }
            price(t.booking?.price, "$where.booking.price", errors)
            t.booking?.priority?.let { priority(it, "$where.booking.priority", errors) }
            t.booking?.bookDaysBefore?.let { lead(it, "$where.booking.bookDaysBefore", errors) }
        }
        checkActivities(trip.activities, stayIds, errors)
        val visits = trip.days.flatMap { d -> d.plan.map { it.id to (d.date to it.activityId) } }
        unique(visits.map { it.first }, "visits", errors)
        val byId = visits.toMap()
        val linked = mutableSetOf<String>()
        trip.commitments.forEachIndexed { i, c ->
            val where = "commitments[$i] (${c.id})"
            if (c.stayId != null && c.stayId !in stayIds) errors += "$where: unknown stay '${c.stayId}'"
            if (c.activityId != null && c.activityId !in activityIds) errors += "$where: unknown activity '${c.activityId}'"
            if ((c.activityId == null) != (c.visitId == null)) errors += "$where: activityId and visitId must appear together"
            c.visitId?.let { id ->
                val visit = byId[id]
                when {
                    visit == null -> errors += "$where.visitId: unknown visit '$id'"
                    visit.first != c.date || visit.second != c.activityId -> errors += "$where.visitId: '$id' has a different date or activity"
                    !linked.add(id) -> errors += "$where.visitId: another commitment already links to '$id'"
                }
            }
            val d = date(c.date, "$where.date", errors)
            if (!inTrip(d)) warnings += "$where: date is outside the trip"
            c.start?.let { time(it, "$where.start", errors) }
            c.end?.let { time(it, "$where.end", errors) }
            c.kind?.let { enum(it, Vocab.commitmentKinds, "$where.kind", errors) }
            price(c.price, "$where.price", errors)
            c.priority?.let { priority(it, "$where.priority", errors) }
            c.bookDaysBefore?.let { lead(it, "$where.bookDaysBefore", errors) }
        }
        val seen = mutableSetOf<String>()
        trip.days.forEachIndexed { i, day ->
            val where = "days[$i] (${day.date})"
            val d = date(day.date, "$where.date", errors)
            if (!seen.add(day.date)) errors += "$where: a second entry for the same date"
            if (!inTrip(d)) warnings += "$where: date is outside the trip"
            if (day.stayId != null && day.stayId !in stayIds) errors += "$where: unknown stay '${day.stayId}'"
            day.kind?.let { enum(it, Vocab.dayKinds, "$where.kind", errors) }
            checkPlan(day.plan, activityIds, where, errors)
        }
    }

    private fun checkPlan(plan: List<PlanItem>, activityIds: Set<String>?, where: String, errors: MutableList<String>) {
        plan.forEachIndexed { j, item ->
            if (item.id.isBlank()) errors += "$where.plan[$j].id: visit id cannot be blank"
            if (item.seriesId?.isBlank() == true) errors += "$where.plan[$j].seriesId: cannot be blank"
            if (item.durationMinutes != null && item.durationMinutes !in 1..1440) errors += "$where.plan[$j].durationMinutes: expected 1–1440"
            if (item.activityId.isBlank() || (activityIds != null && item.activityId !in activityIds)) errors += "$where.plan[$j]: unknown activity '${item.activityId}'"
            enum(item.slot, Vocab.slots, "$where.plan[$j].slot", errors)
            item.status?.let { enum(it, Vocab.statuses, "$where.plan[$j].status", errors) }
            item.time?.let { time(it, "$where.plan[$j].time", errors) }
        }
    }

    /** [stayIds] null skips the stay check: an activities file names stays that the import matches later. */
    private fun checkActivities(activities: List<Activity>, stayIds: Set<String>?, errors: MutableList<String>) {
        activities.forEachIndexed { i, a ->
            val where = "activities[$i] (${a.id})"
            if (stayIds != null && a.stayId !in stayIds) errors += "$where: unknown stay '${a.stayId}'"
            if (a.name.isBlank()) errors += "$where: name is empty"
            a.stars?.let { if (it !in 1..3) errors += "$where.stars: must be 1, 2 or 3; got $it" }
            a.confidence?.let { enum(it, Vocab.confidences, "$where.confidence", errors) }
            a.weatherNeeds.forEach { enum(it, Vocab.weatherNeeds, "$where.weatherNeeds", errors) }
            a.bestTime.forEach { enum(it, Vocab.bestTimes, "$where.bestTime", errors) }
            a.origin?.let { enum(it, Vocab.origins, "$where.origin", errors) }
            a.availability.forEach { w ->
                w.days.forEach { enum(it, Vocab.weekdays, "$where.availability.days", errors) }
                w.start?.let { time(it, "$where.availability.start", errors) }
                w.end?.let { time(it, "$where.availability.end", errors) }
            }
            a.checkedOn?.let { date(it, "$where.checkedOn", errors) }
            if (a.userStatus != null && a.userStatus != USER_WONT_DO) errors += "$where.userStatus: only '$USER_WONT_DO' is allowed. Record completion on the visit."
            a.booking?.let { b ->
                if (b.status !in listOf("needed", BOOKING_ONSITE)) errors += "$where.booking.status: expected needed or onsite"
                if (b.ref != null) errors += "$where.booking.ref: put the reservation reference on a commitment"
            }
            price(a.booking?.price, "$where.booking.price", errors)
            a.booking?.priority?.let { priority(it, "$where.booking.priority", errors) }
            a.booking?.bookDaysBefore?.let { lead(it, "$where.booking.bookDaysBefore", errors) }
            checkPlace(a.place, where, errors)
        }
    }

    private fun checkPlace(p: Place?, where: String, errors: MutableList<String>) {
        if (p == null) return
        p.lat?.let { if (it !in -90.0..90.0) errors += "$where.place.lat: must be between -90 and 90" }
        p.lng?.let { if (it !in -180.0..180.0) errors += "$where.place.lng: must be between -180 and 180" }
    }

    private fun unique(ids: List<String>, label: String, errors: MutableList<String>): Set<String> {
        val seen = mutableSetOf<String>()
        ids.forEach { if (!seen.add(it)) errors += "$label: duplicate id '$it'" }
        return seen
    }

    private fun date(s: String, where: String, errors: MutableList<String>): LocalDate? =
        runCatching { LocalDate.parse(s) }.getOrElse { errors += "$where: \"$s\" is not a date (YYYY-MM-DD)"; null }

    private val timeRe = Regex("^([01]\\d|2[0-3]):[0-5]\\d$")

    private fun time(s: String, where: String, errors: MutableList<String>) {
        if (!timeRe.matches(s)) errors += "$where: \"$s\" is not a time (HH:MM, 24-hour)"
    }

    private fun enum(value: String, allowed: List<String>, where: String, errors: MutableList<String>) {
        if (value !in allowed) errors += "$where: must be one of ${allowed.joinToString(", ")}; got \"$value\""
    }

    private fun price(p: Price?, where: String, errors: MutableList<String>, lodging: Boolean = false) {
        if (p == null) return
        p.unit?.let { enum(it, Vocab.priceUnits, "$where.unit", errors) }
        if (p.unit == UNIT_NIGHT && !lodging) errors += "$where.unit: \"night\" is only for lodging; give this price for the whole item"
        if (p.amount < 0 || (p.max ?: 0.0) < 0) errors += "$where: must not be negative"
        if (p.max != null && p.max < p.amount) errors += "$where: max is below amount"
        if (p.currency != null && !isCurrencyCode(p.currency)) errors += "$where.currency: \"${p.currency}\" is not a currency code like USD"
    }

    private fun priority(p: Int, where: String, errors: MutableList<String>) {
        if (p !in 1..3) errors += "$where: must be 1, 2 or 3; got $p"
    }

    private fun lead(days: Int, where: String, errors: MutableList<String>) {
        if (days < 0) errors += "$where: a number of days, 0 or more; got $days"
    }

    private fun zone(tz: String, where: String, errors: MutableList<String>) {
        runCatching { ZoneId.of(tz) }.onFailure {
            errors += "$where: '$tz' is not an IANA time zone (e.g. America/Argentina/Buenos_Aires)"
        }
    }
}
