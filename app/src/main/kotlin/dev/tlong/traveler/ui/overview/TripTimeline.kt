package dev.tlong.traveler.ui.overview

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
