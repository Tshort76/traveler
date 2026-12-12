package dev.tlong.traveler.ui.stay

import dev.tlong.traveler.domain.WorkBlock
import dev.tlong.traveler.domain.window

internal enum class WorkBand { NONE, START, INSIDE, END }

/** Combine adjacent editing blocks for display only. A gap always breaks the shaded line. */
private fun workSpans(blocks: List<WorkBlock>): List<WorkBlock> {
    val spans = mutableListOf<WorkBlock>()
    for (block in blocks.sortedBy { it.start }) {
        val last = spans.lastOrNull()
        if (last == null || last.end < block.start) spans += block
        else spans[spans.lastIndex] = last.copy(end = maxOf(last.end, block.end))
    }
    return spans
}

internal fun workTimeline(events: List<ItineraryRow>, blocks: List<WorkBlock>): List<ItineraryRow> {
    if (blocks.isEmpty()) return events
    val spans = workSpans(blocks)
    val rows = mutableListOf<ItineraryRow>()
    // Stable sorting places the boundary before events at exactly the same time.
    for (span in spans) {
        rows += ItineraryRow(span.start, "", "", band = WorkBand.START)
        rows += ItineraryRow(span.end, "", "", band = WorkBand.END)
    }
    for (event in events) {
        var minute = event.minute
        val span = spans.firstOrNull { minute in it.startMinute until it.endMinute }
        // Prefer the free part of a flexible slot without assigning it a clock time.
        if (span != null && event.time == null && event.slot != null && span.endTime < event.slot.window().endInclusive) {
            minute = span.endMinute
        }
        val inside = span != null && minute < span.endMinute
        val finish = minuteOf(event.end) ?: (minute + (event.minutes ?: 1))
        val conflict = event.time != null && !event.isWork && spans.any {
            minute < it.endMinute && maxOf(finish, minute + 1) > it.startMinute
        }
        rows += event.copy(minute = minute, band = if (inside) WorkBand.INSIDE else WorkBand.NONE, conflict = conflict)
    }
    return rows.sortedBy { it.minute }
}

private val WorkBlock.startMinute get() = startTime.toSecondOfDay() / 60
private val WorkBlock.endMinute get() = endTime.toSecondOfDay() / 60
