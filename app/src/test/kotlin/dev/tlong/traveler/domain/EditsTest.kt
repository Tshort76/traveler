package dev.tlong.traveler.domain

import dev.tlong.traveler.Fixtures
import dev.tlong.traveler.model.ItemStatus
import dev.tlong.traveler.model.Slot
import dev.tlong.traveler.model.USER_WONT_DO
import dev.tlong.traveler.model.TripReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditsTest {
    private val trip = Fixtures.iguazu.normalized()
    private val sat = "2026-11-07"
    private val sun = "2026-11-08"

    @Test
    fun `moving Saturday's activity to Sunday evening removes it from Saturday`() {
        val ref = Edits.ItemRef(sat, trip.day(sat)!!.plan.single { it.activityId == "hito-tres-fronteras" }.id)
        val moved = Edits.move(trip, ref, sun, Slot.EVENING)
        assertTrue(moved.day(sat)!!.plan.none { it.activityId == "hito-tres-fronteras" })
        val last = moved.day(sun)!!.plan.last()
        assertEquals("hito-tres-fronteras" to "evening", last.activityId to last.slot)
        assertTrue("plan" in moved.day(sun)!!.userEdited && "plan" in moved.day(sat)!!.userEdited)
    }

    @Test
    fun `returning an item to the pool keeps the activity`() {
        val removed = Edits.remove(trip, Edits.ItemRef(sat, trip.day(sat)!!.plan.first().id))
        val id = trip.day(sat)!!.plan[0].activityId
        assertNotNull(removed.activity(id))
        assertTrue(id !in removed.scheduledIds())
    }

    @Test
    fun `deleting an activity removes every placement of it`() {
        val deleted = Edits.deleteActivity(trip, "gran-aventura")
        assertNull(deleted.activity("gran-aventura"))
        assertTrue("gran-aventura" !in deleted.scheduledIds())
        assertNull(deleted.commitments.first { it.id == "boat-gran-aventura" }.activityId)
    }

    @Test
    fun `a selection is marked won't do or deleted together, and nothing else changes`() {
        val ids = setOf("gran-aventura", "feirinha")
        val skipped = Edits.setUserStatus(trip, ids, USER_WONT_DO)
        assertEquals(ids, skipped.activities.filter { it.userStatus == USER_WONT_DO }.map { it.id }.toSet())
        val deleted = Edits.deleteActivities(trip, ids)
        assertEquals(trip.activities.size - 2, deleted.activities.size)
        assertTrue(ids.none { it in deleted.scheduledIds() })
        assertNull(deleted.commitments.first { it.id == "boat-gran-aventura" }.activityId)
    }

    @Test
    fun `two reservations on one day remain independent`() {
        val activity = "sendero-macuco"
        val first = Edits.place(trip, activity, sat, Slot.MORNING, "09:00", durationMinutes = 45)
        val both = Edits.place(first, activity, sat, Slot.AFTERNOON, "15:00", durationMinutes = 90)
        val (am, pm) = both.placementsOf(activity).map { it.item.id }
        val (one, id) = Edits.addBooking(both, sat, "Walk", "09:00", "10:00", null, null, activity, visitId = am)
        val (two, _) = Edits.addBooking(one, sat, "Walk", "15:00", null, null, null, activity, visitId = pm)
        assertEquals(60, two.visit(am)!!.item.visitMinutes(two.activity(activity), two.reservation(am)))
        val result = Edits.deleteBooking(two, id)
        assertNull(result.reservation(am))
        assertEquals(45, result.visit(am)!!.item.durationMinutes)
        assertEquals("15:00", result.reservation(pm)?.start)
        assertEquals(90, result.visit(pm)!!.item.durationMinutes)
        assertTrue(TripReader.read(dev.tlong.traveler.model.TripJson.encode(result)).ok)
    }

    @Test
    fun `a finite series has independent visits and later edits skip completed or reserved dates`() {
        val dates = listOf(sat, sun, "2026-11-09", "2026-11-10")
        val series = Edits.schedule(trip, "sendero-macuco", dates, Slot.MORNING, "06:00", 45)
        val visits = series.placementsOf("sendero-macuco")
        assertEquals(4, visits.map { it.item.id }.distinct().size)
        assertNotNull(visits.map { it.item.seriesId }.distinct().single())
        fun ref(i: Int) = Edits.ItemRef(dates[i], visits[i].item.id)
        val done = Edits.setStatus(series, ref(1), ItemStatus.DONE)
        assertTrue("sendero-macuco" !in Edits.doneIds(done))
        val (booked, id) = Edits.addBooking(done, dates[2], "Guided walk", "09:00", null, null, null,
            "sendero-macuco", visitId = ref(2).visitId)
        val changed = Edits.schedule(booked, "sendero-macuco", listOf(sat), Slot.MORNING, "07:00", 60, ref(0), following = true)
        assertEquals(listOf("07:00", "06:00", "09:00", "07:00"), changed.placementsOf("sendero-macuco").map { it.item.time })
        assertEquals(listOf(60, 45, 45, 60), changed.placementsOf("sendero-macuco").map { it.item.durationMinutes })
        assertEquals(changed, Edits.remove(changed, ref(2)))
        val moved = Edits.updateBooking(changed, id) { it.copy(date = sun, start = "16:00") }
        assertEquals(4, moved.placementsOf("sendero-macuco").size)
        assertEquals("done", moved.visit(ref(1).visitId)?.item?.status)
        assertEquals(sun, moved.visit(ref(2).visitId)?.date)
        assertEquals("16:00", moved.reservation(ref(2).visitId)?.start)
        assertTrue(TripReader.read(dev.tlong.traveler.model.TripJson.encode(moved)).ok)
    }

    @Test
    fun `two entries with the same title get distinct ids and the trip stays valid`() {
        val (t1, a) = Edits.addCustom(trip, "iguazu", "Laundry")
        val (t2, b) = Edits.addCustom(t1, "iguazu", "Laundry")
        assertTrue(a != b)
        val errors = mutableListOf<String>()
        TripReader.check(t2, errors, mutableListOf())
        assertEquals(emptyList<String>(), errors)
    }

    @Test
    fun `editing a suggestion records which fields carry the traveler's wording`() {
        val t = Edits.updateActivity(trip, "feirinha") { it.copy(name = "Feirinha dinner", short = "Cheese and wine") }
        assertEquals(setOf("name", "short"), t.activity("feirinha")!!.userEdited.toSet())
    }

    @Test
    fun `a day note edit is kept verbatim and marked`() {
        val words = "  my own words, exactly  "
        val day = Edits.setDayNote(trip, "2026-11-09", words).day("2026-11-09")!!
        assertEquals(words, day.note)
        assertTrue("note" in day.userEdited)
    }

    @Test
    fun `a personal entry goes where it is put among the untimed items`() {
        val (t, id) = Edits.addCustom(trip, "iguazu", "Coffee")
        assertTrue(t.activity(id)!!.isCustom)
        fun afternoon(pos: Int) = Edits.place(t, id, sun, Slot.AFTERNOON, positionInSlot = pos).day(sun)!!.plan
            .filter { Slot.of(it.slot) == Slot.AFTERNOON }.map { it.activityId }
        assertEquals(listOf("gran-aventura", id, "circuito-inferior"), afternoon(0))
        assertEquals(listOf("gran-aventura", "circuito-inferior", id), afternoon(99))
    }

    @Test
    fun `fixed-time items sort by time within their slot, ahead of untimed ones`() {
        val morning = { t: dev.tlong.traveler.model.Trip -> t.day(sun)!!.plan.filter { Slot.of(it.slot) == Slot.MORNING }.map { it.activityId } }
        // The file lists the afternoon untimed-first; loading sorts the 14:00 boat ahead.
        assertEquals(listOf("gran-aventura", "circuito-inferior"), trip.day(sun)!!.plan.filter { Slot.of(it.slot) == Slot.AFTERNOON }.map { it.activityId })
        val superior = Edits.ItemRef(sun, trip.day(sun)!!.plan.single { it.activityId == "circuito-superior" }.id)
        assertEquals(listOf("circuito-superior", "garganta-del-diablo"), morning(Edits.setTime(trip, superior, "07:00")))
        // A drag that puts an untimed item above a timed one snaps back.
        val dragged = Edits.setPlan(trip, sun, trip.day(sun)!!.plan.sortedBy { it.activityId != "circuito-superior" })
        assertEquals(listOf("garganta-del-diablo", "circuito-superior"), morning(dragged))
    }

    @Test
    fun `a booking linked to a suggestion schedules it at the booked time on that day only`() {
        val (t, id) = Edits.addBooking(trip, "2026-11-09", "Macuco guided walk", "16:00", null, "ABC123", null, "sendero-macuco")
        val c = t.commitments.first { it.id == id }
        assertTrue(c.isBooked && c.origin == "user" && c.stayId == "iguazu")
        val item = t.day("2026-11-09")!!.plan.single { it.activityId == "sendero-macuco" }
        assertEquals("16:00" to Slot.AFTERNOON, item.time to Slot.of(item.slot))
        // Rebooking for another day moves it rather than leaving a copy behind.
        val moved = Edits.updateBooking(t, id) { it.copy(date = "2026-11-11", start = "17:00") }
        assertEquals(listOf("2026-11-11"), moved.days.filter { d -> d.plan.any { it.activityId == "sendero-macuco" } }.map { it.date })
        assertTrue(Edits.deleteBooking(moved, id).commitments.none { it.id == id })
    }

    @Test
    fun `two bookings with the same title get distinct ids and the trip stays valid`() {
        val (t1, a) = Edits.addBooking(trip, "2026-11-09", "Dinner", "20:00", null, null, null, null)
        val (t2, b) = Edits.addBooking(t1, "2026-11-10", "Dinner", "20:00", null, null, null, null)
        assertTrue(a != b)
        val errors = mutableListOf<String>()
        TripReader.check(t2, errors, mutableListOf())
        assertEquals(emptyList<String>(), errors)
    }

    @Test
    fun `changing the assistant's booking records which fields are mine`() {
        val t = Edits.updateBooking(trip, "boat-gran-aventura") { it.copy(start = "10:30", end = "12:00") }
        assertEquals(setOf("start", "end"), t.commitments.first { it.id == "boat-gran-aventura" }.userEdited.toSet())
        assertEquals("10:30", t.day(sun)!!.plan.single { it.activityId == "gran-aventura" }.time)
    }

    @Test
    fun `setting a time moves the item to that time's slot`() {
        val ref = Edits.ItemRef(sat, trip.day(sat)!!.plan.first().id)
        val item = Edits.setTime(trip, ref, "19:30").day(sat)!!.plan.first { it.time == "19:30" }
        assertEquals("evening", item.slot)
    }

    @Test
    fun `status is stored only when it differs from planned`() {
        val ref = Edits.ItemRef(sat, trip.day(sat)!!.plan.first().id)
        val done = Edits.setStatus(trip, ref, ItemStatus.DONE)
        assertEquals("done", done.day(sat)!!.plan[0].status)
        assertNull(Edits.setStatus(done, ref, ItemStatus.PROPOSED).day(sat)!!.plan[0].status)
    }

    @Test
    fun `a new length is the traveler's edit, and a range's top below it goes`() {
        listOf(120 to 180, 200 to null).forEach { (minutes, max) ->
            val a = Edits.setDuration(trip, "sendero-macuco", minutes).activities.first { it.id == "sendero-macuco" }
            assertEquals(minutes, a.duration?.minutes)
            assertEquals(max, a.duration?.maxMinutes)
            assertTrue("duration" in a.userEdited)
        }
    }
}
