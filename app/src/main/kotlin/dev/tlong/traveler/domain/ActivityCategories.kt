package dev.tlong.traveler.domain

import dev.tlong.traveler.model.Activity

/** The category tags and their names, as the prompt lists them. */
val TAGS = linkedMapOf(
    "🏛️" to "Architecture", "🌿" to "Nature", "☕" to "Coffee", "🍽️" to "Food", "🎨" to "Art", "🛍️" to "Shopping",
    "📸" to "Viewpoints", "🥾" to "Hikes", "🔁" to "Circuits", "🧗" to "Climbing", "🏡" to "Neighborhoods", "💻" to "Work",
    "🚗" to "Driving", "🎭" to "Culture", "🌊" to "Water", "🌲" to "Forest", "📚" to "Books", "🎵" to "Music",
    "🍸" to "Bars", "💃" to "Dance", "🏊" to "Swimming",
)

/** Keep legacy file values intact. Older general walks can be recategorized in Edit. */
val Activity.categoryTag: String?
    get() = when (tag) {
        "🏔️", "🏃" -> "🥾"
        "🚶" -> null
        else -> tag
    }
