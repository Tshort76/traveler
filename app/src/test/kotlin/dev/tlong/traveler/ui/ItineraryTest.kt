package dev.tlong.traveler.ui

import dev.tlong.traveler.Fixtures
import dev.tlong.traveler.domain.arriveDate
import dev.tlong.traveler.domain.departDate
import dev.tlong.traveler.domain.stay
import dev.tlong.traveler.ui.stay.itineraryRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ItineraryTest {
    private val trip = Fixtures.trip("demo.trip.json")
    private val stay = trip.stay("palermo")!!

    @Test
    fun `overnight arrival precedes flexible plans without assigning them a time or booking`() {
        val rows = itineraryRows(trip, stay, stay.arriveDate, leaving = false)
        assertEquals("13:05", rows.first().time)
        assertEquals("Airport taxi to Palermo", rows[1].title)
        assertEquals("🚕", rows[1].glyph)
        assertEquals(null, rows[1].time)
        assertTrue(rows.last().title.endsWith("✓"))
    }

    @Test
    fun `linked reservation replaces planned time and standalone call sorts between activities`() {
        val date = stay.arriveDate.plusDays(1)
        val reservation = trip.commitments.single { it.id == "team-call" }.copy(
            id = "walk", visitId = "v-avenida-alvear", activityId = "avenida-alvear", start = "09:45", end = null, booked = true,
        )
        val edited = trip.copy(commitments = trip.commitments + reservation)
        val rows = itineraryRows(edited, stay, date, leaving = false)
        assertEquals(listOf("09:45", "12:00", "14:30"), rows.mapNotNull { it.time })
        assertTrue(rows.single { it.activityId == "avenida-alvear" }.title.endsWith("✓"))
        assertEquals("Team planning call · until 13:00", rows.single { it.time == "12:00" }.title)
        assertEquals("×", rows.single { it.activityId == "el-ateneo" }.status)
    }

    @Test
    fun `departure day omits activities at the next stay`() {
        val rows = itineraryRows(trip, stay, stay.departDate, leaving = true)
        assertTrue(rows.single().title.contains("San Telmo"))
    }
}
