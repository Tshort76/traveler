package dev.tlong.traveler.domain

import dev.tlong.traveler.model.Activity
import dev.tlong.traveler.model.Duration
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActivityLengthTest {
    private val activity = Activity("outing", "stay", "Outing")

    @Test
    fun `a range that extends past the afternoon limit counts as a full day`() {
        val outing = activity.copy(duration = Duration(minutes = 180, maxMinutes = 300))
        assertFalse(ActivityLength.AFTERNOON.matches(outing))
        assertTrue(ActivityLength.FULL_DAY.matches(outing))
    }

    @Test
    fun `afternoon accepts unspecified timing but excludes morning-only and unknown duration`() {
        val short = activity.copy(duration = Duration(minutes = 90))
        assertTrue(ActivityLength.AFTERNOON.matches(short))
        assertFalse(ActivityLength.AFTERNOON.matches(short.copy(bestTime = listOf("morning"))))
        assertFalse(ActivityLength.AFTERNOON.matches(activity))
        assertTrue(ActivityLength.ANY.matches(activity))
    }
}
