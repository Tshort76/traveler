package dev.tlong.traveler.domain

import dev.tlong.traveler.model.Activity
import dev.tlong.traveler.model.ItemStatus
import dev.tlong.traveler.model.PlanItem
import dev.tlong.traveler.model.Slot
import dev.tlong.traveler.model.Trip
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

enum class DayPace(val label: String, val buffer: Int, val hours: Span) {
    RELAXED("Relaxed", 45, Span(600, 1080)),
    BALANCED("Balanced", 20, Span(540, 1200)),
    AMBITIOUS("Ambitious", 5, Span(480, 1320)),
}

internal data class DayIdea(val activity: Activity, val time: String, val minutes: Int)
internal data class DayVisit(val item: PlanItem, val activity: Activity, val start: Int?, val minutes: Int, val locked: Boolean) {
    val span get() = start?.let { Span(it, it + minutes) }
}

private fun String?.minute() = this?.toTime()?.toSecondOfDay()?.div(60)
internal fun clockTime(minute: Int) = LocalTime.ofSecondOfDay(minute * 60L).toString()
private fun Slot.range() = window().let { Span(maxOf(480, it.start.toSecondOfDay() / 60), minOf(1320, it.endInclusive.toSecondOfDay() / 60)) }

/** A date-local snapshot for previews. Suggestions never mutate or assign times to existing flexible visits. */
class DayPlanner(
    private val trip: Trip,
    val date: LocalDate,
    work: WorkPlan,
    now: LocalTime? = null,
) {
    private val key = date.toString()
    private val day = trip.day(key)
    val stay = day?.let(trip::stayOf) ?: trip.stayFor(date)
    private val zone = stay?.zone ?: ZoneId.systemDefault()
    private val current = now ?: LocalTime.now(zone).takeIf { date == LocalDate.now(zone) }
    private val plan = Edits.chronological(day?.plan.orEmpty())
    private val activities = trip.activities.associateBy { it.id }
    private val records = trip.commitments.filter { it.date == key }
    private val workBlocks = work.blocksOn(key, stay?.let { workHoursOn(it, date) })
    internal val visits = plan.mapNotNull { item ->
        val a = activities[item.activityId] ?: return@mapNotNull null
        val c = trip.reservation(item.id)
        if (c == null && ItemStatus.of(item.status) == ItemStatus.SKIPPED) return@mapNotNull null
        DayVisit(item, a, (c?.start ?: item.time).minute(), item.visitMinutes(a, c) ?: 60,
            c != null || ItemStatus.of(item.status) != ItemStatus.PROPOSED)
    }
    // A skipped visit can be tried again. Never offer a duplicate of a future or completed visit.
    private val scheduled = trip.days.flatMap { it.plan }.filterNot {
        ItemStatus.of(it.status) == ItemStatus.SKIPPED && trip.reservation(it.id) == null
    }.mapTo(mutableSetOf()) { it.activityId }
    val candidates = trip.activities.filter { it.stayId == stay?.id && !it.isWontDo && it.id !in scheduled }
        .sortedWith(compareByDescending<Activity> { it.stars ?: 0 }.thenBy { it.rank ?: Int.MAX_VALUE })
    private val fixed = buildList {
        workBlocks.forEach { add(Span(it.startTime.toSecondOfDay() / 60, it.endTime.toSecondOfDay() / 60)) }
        records.filter { it.visitId == null }.forEach { c ->
            val start = c.start.minute() ?: return@forEach
            add(Span(start, c.end.minute()?.takeIf { it > start } ?: (start + 60)))
        }
        trip.transfers.forEach { leg ->
            val depart = leg.depart.minute()
            val arrive = leg.arrive.minute()
            if (leg.date == key && depart != null) {
                val start = (depart - 90).coerceAtLeast(0)
                add(Span(start, if (stay?.id == leg.from || arrive == null || arrive < depart) 1440 else arrive))
            }
            if (stay != null && leg.to == stay.id && date == stay.arriveDate && leg.date <= key && arrive != null) {
                add(Span(0, arrive))
            }
        }
    }

    private fun Activity.open(span: Span): Boolean = availability.isEmpty() || availability.any {
        (it.days.isEmpty() || date.weekdayKey() in it.days) &&
            span.start >= (it.start.minute() ?: 0) && span.end <= (it.end.minute() ?: 1440)
    }

    private fun busyExcept(ignore: String?) = fixed + visits.filterNot { it.item.id == ignore }.mapNotNull { it.span }

    /** The calendar falls back to drawing overlapping blocks. Previews must reject that fallback. */
    private fun fitsLoose(ordered: List<DayVisit>, busy: List<Span>): Boolean {
        val taken = busy.toMutableList()
        for (visit in ordered.filter { it.start == null }) {
            val window = Slot.of(visit.item.slot).range()
            val start = DayLayout.firstGap(window, taken, visit.minutes)
            val span = Span(start, start + visit.minutes)
            if (span.end > window.end || taken.any(span::overlaps) || !visit.activity.open(span)) return false
            taken += span
        }
        return true
    }

    private fun available(a: Activity, minutes: Int, window: Span, buffer: Int, except: String? = null, preferred: Int? = null): String? {
        val earliest = maxOf(window.start, current?.let { it.toSecondOfDay() / 60 + 1 } ?: 0)
        val choices = ((earliest + 14) / 15 * 15..window.end - minutes step 15)
        val busy = busyExcept(except)
        val other = visits.filterNot { it.item.id == except }
        val ordered = if (preferred == null) choices.toList() else choices.sortedWith(
            compareBy<Int> { it < preferred }.thenBy { kotlin.math.abs(it - preferred) }
        )
        return ordered.firstOrNull { start ->
            val span = Span(start, start + minutes)
            val padded = Span(start - buffer, span.end + buffer)
            a.open(span) && busy.none(padded::overlaps) && fitsLoose(other, busy + span)
        }?.let(::clockTime)
    }

    internal fun conflict(v: DayVisit): Boolean {
        val span = v.span ?: return false
        if (trip.reservation(v.item.id)?.kind == "work") return false
        return !v.activity.open(span) || busyExcept(v.item.id).any(span::overlaps)
    }

    fun moveTime(visitId: String): String? {
        val visit = visits.firstOrNull { it.item.id == visitId } ?: return null
        if (visit.locked || !conflict(visit)) return null
        return available(visit.activity, visit.minutes, Span(480, 1320), 15, visitId, visit.start)
    }

    internal fun ideas(pace: DayPace, source: List<Activity> = candidates): List<DayIdea> = source.mapNotNull { a ->
        val minutes = a.duration?.minutes ?: 60
        val time = available(a, minutes, pace.hours, pace.buffer) ?: return@mapNotNull null
        DayIdea(a, time, minutes)
    }

    internal fun rainSwap(v: DayVisit): DayIdea? {
        if (v.locked || v.activity.outdoor != true || v.item.seriesId != null || !v.item.note.isNullOrBlank()) return null
        val window = v.span ?: Slot.of(v.item.slot).range()
        return candidates.asSequence().filter { it.outdoor == false && it.booking?.isOnSite != false }.mapNotNull { a ->
            val minutes = a.duration?.minutes ?: 60
            val time = available(a, minutes, window, 0, v.item.id) ?: return@mapNotNull null
            DayIdea(a, time, minutes)
        }.firstOrNull()
    }

    /** Last day with known opening hours in this stay, or the final planning day for an idea with unknown hours. */
    internal val lastChance by lazy {
        val remaining = stay?.let { trip.datesOf(it) }.orEmpty().filter { it > date }
        candidates.filter { a ->
            (a.stars ?: 0) >= 2 && remaining.none { later ->
                a.availability.isEmpty() || a.availability.any { it.days.isEmpty() || later.weekdayKey() in it.days }
            }
        }
    }

    internal fun optimizedRoute(origin: RoutePoint?): RoutePreview? {
        val change = shorterRoute(visits, origin) ?: return null
        if (!fitsLoose(change.order, busyExcept(null))) return null
        val iter = change.order.iterator()
        val active = visits.map { it.item.id }.toSet()
        val reordered = plan.map { if (it.id in active) iter.next().item else it }
        return change.copy(plan = reordered)
    }
}
