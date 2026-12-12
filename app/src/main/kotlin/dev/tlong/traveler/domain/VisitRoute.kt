package dev.tlong.traveler.domain

import dev.tlong.traveler.model.Place
import dev.tlong.traveler.model.PlanItem
import kotlin.math.*

internal data class RoutePoint(val name: String, val lat: Double, val lon: Double) {
    /** Great-circle distance, deliberately independent of any directions provider. */
    fun km(to: RoutePoint): Double {
        val a = sin(Math.toRadians(to.lat - lat) / 2).pow(2) +
            cos(Math.toRadians(lat)) * cos(Math.toRadians(to.lat)) * sin(Math.toRadians(to.lon - lon) / 2).pow(2)
        return 12742 * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }
}

internal fun Place?.point(name: String): RoutePoint? =
    if (this?.lat != null && lng != null) RoutePoint(name, lat, lng) else null

internal val DayVisit.point get() = activity.place.point(activity.name)
internal fun travelMinutes(km: Double, walking: Boolean): Int =
    ceil(km * 1.25 * 60 / (if (walking) 4.5 else 30.0)).toInt()

internal data class RoutePreview(
    val order: List<DayVisit>,
    val savedKm: Double,
    val plan: List<PlanItem> = emptyList(),
)

/** Improve consecutive flexible stops in a single slot. Unknown coordinates and fixed visits are barriers. */
internal fun shorterRoute(visits: List<DayVisit>, origin: RoutePoint?): RoutePreview? {
    fun DayVisit.movable() = !locked && start == null && point != null
    val result = visits.toMutableList()
    var saved = 0.0
    var i = 0
    while (i < result.size) {
        val first = result[i]
        if (!first.movable()) { i++; continue }
        var end = i + 1
        while (end < result.size && result[end].movable() && result[end].item.slot == first.item.slot) end++
        val before = if (i == 0) origin else result[i - 1].point
        val after = result.getOrNull(end)?.point
        val group = result.subList(i, end)
        // Reversing a section only changes the distances at its two ends.
        for (left in group.indices) for (right in left + 1 until group.size) {
            val prev = if (left == 0) before else group[left - 1].point
            val next = if (right == group.lastIndex) after else group[right + 1].point
            val a = group[left].point!!
            val b = group[right].point!!
            val gain = (prev?.let { it.km(a) - it.km(b) } ?: 0.0) + (next?.let { it.km(b) - it.km(a) } ?: 0.0)
            if (gain > 0.01) {
                group.subList(left, right + 1).reverse()
                saved += gain
            }
        }
        i = end
    }
    return if (saved > 0.05) RoutePreview(result, saved) else null
}
