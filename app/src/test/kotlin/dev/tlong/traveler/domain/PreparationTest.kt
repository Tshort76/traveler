package dev.tlong.traveler.domain

import dev.tlong.traveler.Fixtures
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class PreparationTest {
    private val trip = Fixtures.trip("demo.trip.json")
    private val date = LocalDate.parse("2027-10-23")

    @Test fun boatDepartureIncludesCheckInAndBufferExactlyOnce() {
        val boat = trip.departures(date).single { it.key == "visit:v-valdes-whales" }
        assertEquals(80, boat.travel)
        assertEquals(30, boat.early)
        val plan = LeavePlan(boat.travel!!, boat.early!!, 20)
        assertEquals("07:20", plan.leave(boat).toLocalTime().hhmm())
        assertEquals("09:00", plan.arrive(boat).toLocalTime().hhmm())
        assertEquals(date.minusDays(1), plan.leave(boat.copy(start = boat.start.withHour(1))).toLocalDate())
    }

    @Test fun personalEventRemainsUnestimatedWhenTravelIsUnknown() {
        val coffee = trip.departures(LocalDate.parse("2027-10-19")).single()
        assertEquals("Coffee with Marta", coffee.title)
        assertNull(coffee.travel)
    }

    @Test fun rainGearDependsOnWeatherAndOutdoorPlans() {
        assertTrue("Take a rain jacket" in trip.prepTasks(date, true, false, false))
        assertFalse("Take a rain jacket" in trip.prepTasks(date, false, false, false))
    }

    @Test fun onlyNextClockOccurrenceCanBecomeAnAlarm() {
        val now = java.time.ZonedDateTime.parse("2027-10-22T21:05:00-03:00")
        assertTrue(isNextAlarm(now.plusHours(10), now))
        assertFalse(isNextAlarm(now.minusHours(1), now))
        assertFalse(isNextAlarm(now.plusHours(25), now))
    }
}
