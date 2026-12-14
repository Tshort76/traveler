package dev.tlong.traveler.ui.overview

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import dev.tlong.traveler.domain.dates
import dev.tlong.traveler.domain.day
import dev.tlong.traveler.domain.destinations
import dev.tlong.traveler.domain.stay
import dev.tlong.traveler.domain.stayFor
import dev.tlong.traveler.model.Stay
import dev.tlong.traveler.model.Trip
import java.time.LocalDate

internal data class TimelineDay(val date: LocalDate, val stay: Stay, val section: String)

/**
 * A shared travel date has one owner. Fold home-airport dates into the adjacent
 * destination, retaining their actual stay for weather, work and overnight arrivals.
 */
internal fun Trip.timelineDays(): List<TimelineDay> {
    val stops = destinations
    if (stops.isEmpty()) return emptyList()
    return dates().mapNotNull { date ->
        val owner = stay(day(date.toString())?.stayId) ?: stayFor(date) ?: return@mapNotNull null
        val section = when (owner.id) {
            stays.first().id -> stops.first()
            stays.last().id -> stops.last()
            else -> owner
        }
        TimelineDay(date, owner, section.id)
    }
}

@Composable
internal fun ExpandButton(expanded: Boolean, all: Boolean = false, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.primary
    IconButton(onClick = onClick) {
        Canvas(Modifier.size(24.dp)) {
            fun chevron(y: Float) {
                val dy = if (expanded) -2.5.dp.toPx() else 2.5.dp.toPx()
                val point = Offset(center.x, y + dy)
                for (side in listOf(-1, 1)) {
                    drawLine(color, Offset(center.x + side * 5.dp.toPx(), y - dy), point, 2.dp.toPx(), StrokeCap.Round)
                }
            }
            if (all) {
                chevron(center.y - 3.5.dp.toPx())
                chevron(center.y + 3.5.dp.toPx())
            } else chevron(center.y)
        }
    }
}
