package dev.tlong.traveler.domain

import dev.tlong.traveler.model.Activity
import dev.tlong.traveler.model.Slot

/** Use the longer estimate when checking whether an outing fits. */
val Activity.estimatedMinutes: Int?
    get() = listOfNotNull(duration?.minutes, duration?.maxMinutes).maxOrNull()?.takeIf { it > 0 }

enum class ActivityLength(val label: String) {
    ANY("Any"),
    TWO_HOURS("Up to 2 h"),
    AFTERNOON("Afternoon"),
    FULL_DAY("Over 4 h");

    fun matches(activity: Activity): Boolean {
        if (this == ANY) return true
        val minutes = activity.estimatedMinutes ?: return false
        return when (this) {
            ANY -> true
            TWO_HOURS -> minutes <= 120
            AFTERNOON -> minutes <= 240 &&
                (activity.bestTime.isEmpty() || Slot.AFTERNOON.key in activity.bestTime)
            FULL_DAY -> minutes > 240
        }
    }
}
