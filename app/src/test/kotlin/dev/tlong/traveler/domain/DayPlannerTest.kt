package dev.tlong.traveler.domain

import dev.tlong.traveler.Fixtures
import dev.tlong.traveler.model.*
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class DayPlannerTest {
    private val trip = Fixtures.trip("demo.trip.json")
    private val date = LocalDate.parse("2027-10-19")
    private val key = date.toString()
    private val stay = trip.stay("palermo")!!
    private val empty = WorkPlan(mapOf(key to emptyList()))
    private val visit = "v-ride-along"
    private val idea = Activity("art", stay.id, "Gallery", duration = Duration(60), outdoor = false, stars = 3)
    private val base = trip.copy(activities = trip.activities + idea, commitments = emptyList(),
        days = listOf(Day(key, stay.id)))

    @Test fun moveAvoidsBothWorkAndTheFlexibleWalk() {
        val planner = DayPlanner(trip, date, WorkPlan(), LocalTime.MIN)
        val time = planner.moveTime(visit)!!
        assertFalse(time in "11:00".."15:00")
        val changed = Edits.setTime(trip, Edits.ItemRef(key, visit), time)
        assertEquals("14:30", trip.visit(visit)!!.item.time)
        assertEquals(time, changed.visit(visit)!!.item.time)
        assertNull(DayPlanner(changed, date, WorkPlan()).moveTime(visit))
        assertNull(DayPlanner(trip, date, empty).moveTime(visit))
    }

    @Test fun openingHoursAndPaceBoundAnEntireVisit() {
        val hours = idea.copy(availability = listOf(Window(start = "10:00", end = "11:00")))
        val planner = DayPlanner(base, date, WorkPlan(), LocalTime.MIN)
        assertTrue(planner.ideas(DayPace.AMBITIOUS, listOf(hours)).isEmpty())
        val free = DayPlanner(base, date, empty, LocalTime.MIN)
        assertEquals("10:00", free.ideas(DayPace.BALANCED, listOf(hours)).single().time)
        assertTrue(free.ideas(DayPace.BALANCED, listOf(hours.copy(duration = Duration(61)))).isEmpty())
        assertTrue(DayPlanner(base, date, empty, LocalTime.NOON).ideas(DayPace.BALANCED, listOf(hours)).isEmpty())
        assertEquals("10:00", free.ideas(DayPace.RELAXED, listOf(idea)).single().time)
        assertEquals("08:00", free.ideas(DayPace.AMBITIOUS, listOf(idea)).single().time)
    }

    @Test fun rainPlansSkipReservationsAndKeepTheOriginalTimeWindow() {
        val scheduled = Edits.place(base, "avenida-alvear", key, Slot.AFTERNOON, "15:00")
        val planner = DayPlanner(scheduled, date, empty, LocalTime.MIN)
        val walk = planner.visits.single()
        val alternate = planner.rainSwap(walk)!!
        assertEquals("15:00", alternate.time)
        assertEquals(false, alternate.activity.outdoor)
        val booked = Edits.addBooking(scheduled, key, "Walk", "15:00", null, null, null,
            walk.activity.id, visitId = walk.item.id).first
        val fixed = DayPlanner(booked, date, empty)
        assertNull(fixed.rainSwap(fixed.visits.single()))
        assertNull(fixed.moveTime(walk.item.id))
    }

    @Test fun lastChanceUsesFinalStayDayAndOmitsAlreadyPlannedIdeas() {
        assertFalse(idea in DayPlanner(base, date.minusDays(1), empty).lastChance)
        assertTrue(idea in DayPlanner(base, date, empty).lastChance)
        val added = Edits.place(base, idea.id, key, Slot.AFTERNOON)
        assertFalse(idea in DayPlanner(added, date, empty).lastChance)
    }

    @Test fun shorterRoutePreservesIdsAndStopsAtFixedVisits() {
        val origin = RoutePoint("Hotel", 1.0, 1.0)
        val near = idea.copy(id = "near", place = Place(lat = 1.0, lng = 1.01))
        val far = idea.copy(id = "far", place = Place(lat = 1.0, lng = 1.03))
        val stops = base.copy(activities = base.activities + listOf(near, far))
        val first = Edits.place(stops, "far", key, Slot.AFTERNOON)
        val both = Edits.place(first, "near", key, Slot.AFTERNOON)
        val proposal = DayPlanner(both, date, empty).optimizedRoute(origin)!!
        assertEquals(both.day(key)!!.plan.reversed(), proposal.plan)
        assertEquals(2.22, proposal.savedKm, .02)
        val anchored = Edits.setTime(both, Edits.ItemRef(key, proposal.plan.last().id), "14:00")
        assertNull(DayPlanner(anchored, date, empty).optimizedRoute(origin))
        val full = WorkPlan(mapOf(key to listOf(WorkBlock("12:00", "17:00"))))
        assertNull(DayPlanner(both, date, full).optimizedRoute(origin))
    }
}
