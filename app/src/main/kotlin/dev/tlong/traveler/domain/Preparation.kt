package dev.tlong.traveler.domain

import dev.tlong.traveler.model.ItemStatus
import dev.tlong.traveler.model.Place
import dev.tlong.traveler.model.Trip
import java.time.LocalDate
import java.time.ZonedDateTime

/** A clock alarm has no date. Offer it only for the next occurrence in the phone zone. */
internal fun isNextAlarm(target: ZonedDateTime, now: ZonedDateTime): Boolean {
    if (target.zone != now.zone || target.offset != now.offset) return false
    val today = now.toLocalDate().atTime(target.toLocalTime()).atZone(now.zone)
    return target == (if (today > now) today else today.plusDays(1)) && target > now
}

internal data class Departure(
    val key: String,
    val title: String,
    val start: ZonedDateTime,
    val destination: Place?,
    val travel: Int?,
    val early: Int?,
    val guidance: String?,
)

internal data class LeavePlan(val travel: Int, val early: Int, val buffer: Int) {
    fun arrive(event: Departure): ZonedDateTime = event.start.minusMinutes(early.toLong())
    fun leave(event: Departure): ZonedDateTime = arrive(event).minusMinutes(travel.toLong() + buffer)
}

// Only use explicit one-way durations and check-in instructions as editable suggestions.
private val oneWay = Regex("""\b(?:(\d{1,2})\s*h(?:ours?)?\s*(\d{1,2})?(?:\s*min(?:utes?)?)?|(\d{1,3})\s*min(?:utes?)?)\s+each way\b""", RegexOption.IGNORE_CASE)
private val checkIn = Regex("""\bcheck[- ]in\s+(\d{1,3})\s+min(?:utes?)?\s+(?:before|early)\b""", RegexOption.IGNORE_CASE)

internal fun Trip.departures(date: LocalDate): List<Departure> {
    val day = day(date.toString()) ?: return emptyList()
    val base = stayOf(day)
    val linked = commitments.filter { it.date == day.date && it.visitId != null }.associateBy { it.visitId }
    return buildList {
        for (item in day.plan) {
            val a = activity(item.activityId) ?: continue
            val c = linked[item.id]
            if (ItemStatus.of(item.status) != ItemStatus.PROPOSED || c?.kind == "work") continue
            val start = (c?.start ?: item.time)?.toTime() ?: continue
            val stay = stay(a.stayId) ?: base ?: continue
            val guide = a.practical?.transport
            val match = oneWay.find(guide.orEmpty())
            val minutes = match?.let { (it.groupValues[1].toIntOrNull() ?: 0) * 60 + (it.groupValues[2].toIntOrNull() ?: it.groupValues[3].toIntOrNull() ?: 0) }
            val early = checkIn.find(c?.notes.orEmpty())?.groupValues?.get(1)?.toInt()
            add(Departure("visit:${item.id}", c?.title ?: a.name, date.atTime(start).atZone(stay.zone),
                c?.place ?: a.place, minutes?.takeIf { it <= 1440 }, early, listOfNotNull(c?.notes, guide).joinToString("\n").ifBlank { null }))
        }
        for (c in commitments) {
            if (c.date != day.date || c.visitId != null || c.kind == "work") continue
            val start = c.start?.toTime() ?: continue
            val stay = stay(c.stayId) ?: base ?: continue
            add(Departure("commitment:${c.id}", c.title, date.atTime(start).atZone(stay.zone), c.place, null,
                checkIn.find(c.notes.orEmpty())?.groupValues?.get(1)?.toInt(), c.notes))
        }
        for (t in transfers) {
            if (t.date != day.date) continue
            val start = t.depart?.toTime() ?: continue
            val stay = stay(t.from) ?: base ?: continue
            add(Departure("transfer:${t.id}", "${stay.name} → ${this@departures.stay(t.to)?.name ?: t.to}", date.atTime(start).atZone(stay.zone),
                t.fromPlace, null, null, t.details))
        }
    }.sortedBy { it.start.toInstant() }
}

internal fun Trip.prepTasks(date: LocalDate, rain: Boolean, hot: Boolean, cold: Boolean): List<String> {
    val plans = day(date.toString())?.plan.orEmpty().filter { ItemStatus.of(it.status) == ItemStatus.PROPOSED }
        .mapNotNull { activity(it.activityId) }
    return buildList {
        if (transfers.any { it.date == date.toString() } || plans.isNotEmpty()) add("Save directions for offline use")
        if (transfers.any { it.date == date.toString() && it.shownMode == "flight" }) add("Check travel documents and boarding passes")
        if (plans.any { it.outdoor == true }) {
            add("Pack water and sun protection")
            if (rain) add("Take a rain jacket")
            if (hot) add("Pack extra water")
            if (cold) add("Bring a warm layer")
        }
        if (plans.any { it.tag == "🥾" || it.name.contains("hike", true) }) add("Set out walking shoes")
        plans.mapNotNull { it.practical?.weather }.distinct().forEach {
            add(if (it.contains("wind", true)) "Check wind with the operator. $it" else it)
        }
    }
}
