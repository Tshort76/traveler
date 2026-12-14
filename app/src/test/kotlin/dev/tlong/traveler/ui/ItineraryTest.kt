package dev.tlong.traveler.ui

import dev.tlong.traveler.Fixtures
import dev.tlong.traveler.domain.dates
import dev.tlong.traveler.ui.overview.timelineDays
import dev.tlong.traveler.domain.arriveDate
import dev.tlong.traveler.domain.departDate
import dev.tlong.traveler.domain.stay
import dev.tlong.traveler.ui.stay.itineraryRows
import dev.tlong.traveler.ui.stay.ItineraryRow
import dev.tlong.traveler.ui.stay.activityTickets
import dev.tlong.traveler.ui.stay.ticket
import dev.tlong.traveler.ui.stay.Ticket
import dev.tlong.traveler.ui.stay.WorkBand
import dev.tlong.traveler.ui.stay.workTimeline
import dev.tlong.traveler.domain.WorkBlock
import dev.tlong.traveler.domain.WorkPlan
import dev.tlong.traveler.domain.workHoursOn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ItineraryTest {
    private val trip = Fixtures.trip("demo.trip.json")
    private val stay = trip.stay("palermo")!!

    @Test
    fun `trip timeline assigns every day once including both home airport dates`() {
        val days = trip.timelineDays()
        assertEquals(trip.dates(), days.map { it.date })
        assertEquals("palermo", days.first().section)
        assertEquals("lax-out", days.first().stay.id)
        assertEquals("madryn", days.last().section)
        assertEquals("lax-back", days.last().stay.id)
        val change = days.single { it.date == stay.departDate }
        assertEquals("san-telmo", change.section)
        val rows = itineraryRows(trip, change.stay, change.date, leaving = false)
        assertEquals(1, rows.count { it.glyph == "🚕" })
        assertEquals(1, rows.count { it.activityId == "teatro-colon" })
    }

    @Test
    fun `a compact trip without explicit days still has a full timeline`() {
        val minimal = Fixtures.trip("minimal.trip.json").copy(days = emptyList())
        assertEquals(minimal.dates(), minimal.timelineDays().map { it.date })
    }

    @Test
    fun `activities show a needed ticket for unplanned ideas and outstanding repeat visits`() {
        val dinner = trip.commitments.single { it.activityId == "don-julio" }
        val days = trip.days.map { day ->
            val visit = day.plan.singleOrNull { it.id == dinner.visitId }
            if (visit == null) day else day.copy(plan = day.plan + visit.copy(id = "second-dinner", status = "proposed"))
        }
        assertEquals(Ticket.BOOKED, trip.activityTickets()["don-julio"])
        assertEquals(Ticket.NEEDED, trip.copy(days = days).activityTickets()["don-julio"])
        assertEquals(Ticket.NEEDED, trip.copy(days = emptyList(), commitments = emptyList()).activityTickets()["teatro-colon"])
    }

    @Test
    fun `linked open reservation alone is enough to show the ticket`() {
        val edited = trip.copy(
            activities = trip.activities.map { it.copy(booking = null) },
            commitments = trip.commitments.map { it.copy(booked = false) },
        )
        assertEquals(Ticket.NEEDED, edited.activityTickets()["don-julio"])
    }

    @Test
    fun `activities retain confirmed tickets and omit onsite or inactive requests`() {
        val tour = trip.activities.single { it.id == "teatro-colon" }
        val onsite = trip.activities.single { it.id == "punta-loma" }
        assertEquals(Ticket.NEEDED, tour.ticket(false, false, false))
        assertEquals(Ticket.BOOKED, tour.ticket(true, true, false))
        assertEquals(Ticket.BOOKED, tour.ticket(true, true, true))
        assertEquals(null, tour.ticket(false, false, true))
        assertEquals(null, onsite.ticket(false, false, false))
        assertEquals(null, tour.copy(booking = null).ticket(false, false, false))
    }

    @Test
    fun `overnight arrival precedes flexible plans without assigning them a time or booking`() {
        val rows = itineraryRows(trip, stay, stay.arriveDate, leaving = false)
        assertEquals("13:05", rows.first().time)
        assertEquals("Airport taxi to Palermo", rows[1].title)
        assertEquals("🚕", rows[1].glyph)
        assertEquals(null, rows[1].time)
        val dinner = rows.single { it.activityId == "don-julio" }
        assertEquals(Ticket.BOOKED, dinner.ticket)
        assertEquals("Don Julio", dinner.title)
        val unbooked = trip.copy(commitments = trip.commitments.filterNot { it.activityId == "don-julio" })
        val open = itineraryRows(unbooked, stay, stay.arriveDate, false).single { it.activityId == "don-julio" }
        assertEquals(Ticket.NEEDED, open.ticket)
        assertEquals(dinner.title, open.title)
        assertEquals(null, rows[1].ticket)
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
        val call = rows.single { it.time == "12:00" }
        assertEquals("Team planning call", call.title)
        assertEquals("13:00", call.end)
        assertEquals("×", rows.single { it.activityId == "el-ateneo" }.status)
    }

    @Test
    fun `departure day omits activities at the next stay`() {
        val rows = itineraryRows(trip, stay, stay.departDate, leaving = true)
        assertTrue(rows.single().title.contains("San Telmo"))
    }

    @Test
    fun `work on Tuesday highlights coffee but leaves the call and unscheduled walk alone`() {
        val date = stay.arriveDate.plusDays(1)
        val events = itineraryRows(trip, stay, date, false)
        val rows = workTimeline(events, WorkPlan.defaultBlocks(workHoursOn(stay, date)))
        assertEquals(listOf("11:00", "12:00", "14:30", "15:00", null, null), rows.map { it.time })
        assertEquals("14:30", rows.single { it.conflict }.time)
        assertEquals(WorkBand.INSIDE, rows[1].band)
        assertEquals(WorkBand.NONE, rows[4].band)
        assertEquals(events, workTimeline(events, emptyList()))
    }

    @Test
    fun `split shifts keep a gap and conflicts use the full event duration with exclusive ends`() {
        val blocks = listOf(WorkBlock("14:00", "16:00"), WorkBlock("10:00", "12:00"))
        val events = listOf("09:00", "09:30", "10:00", "12:00", "14:00", "16:00").map {
            ItineraryRow(it, "", "Visit", minutes = 60)
        }
        val rows = workTimeline(events, blocks)
        assertEquals(listOf("09:30", "10:00", "14:00"), rows.filter { it.conflict }.map { it.time })
        assertEquals(listOf(WorkBand.END, WorkBand.NONE), rows.filter { it.time == "12:00" }.map { it.band })
        assertEquals(listOf(WorkBand.START, WorkBand.INSIDE), rows.filter { it.time == "14:00" }.map { it.band })
        assertEquals(4, workTimeline(emptyList(), blocks).size)
    }
}
