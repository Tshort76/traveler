package dev.tlong.traveler.domain

import dev.tlong.traveler.Fixtures
import dev.tlong.traveler.model.ItemStatus
import dev.tlong.traveler.model.Link
import dev.tlong.traveler.model.Slot
import dev.tlong.traveler.model.TripReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The brief's validation scenario: a revision arrives after the traveler has edited the plan. */
class MergeTest {
    private val base = Fixtures.iguazu
    private val incoming = Fixtures.iguazuR2
    private val myMondayNote = "Work; then the Feirinha with a book."

    private val customId = "my-laundry"
    private val local = run {
        var t = base.normalized()
        t = Edits.setDayNote(t, "2026-11-09", myMondayNote)                       // conflicts with r2's Monday note
        val hito = Edits.ItemRef("2026-11-07", "v-hito-tres-fronteras")
        t = Edits.move(t, hito, "2026-11-08", Slot.EVENING)                         // Sunday plan: both sides change it
        t = Edits.setStatus(t, Edits.ItemRef("2026-11-07", "v-jardin-picaflores"), ItemStatus.DONE)    // Saturday: only mine
        val (withCustom, id) = Edits.addCustom(t, "iguazu", "Laundry", note = "Hotel does it by weight")
        t = Edits.place(withCustom, id, "2026-11-10", Slot.MORNING)
        t = Edits.place(t, "isla-san-martin", "2026-11-12", Slot.MORNING)          // r2 drops it; I scheduled it
        t = Edits.deleteActivity(t, "la-aripuca")                                   // r2 leaves it unchanged
        t = Edits.setUserNote(t, "feirinha", "Try the provoleta")
        t = Edits.setUserStatus(t, "feirinha", "wontdo")
        check(id == customId)
        t
    }

    private val plan = Merge.plan(base, local, incoming)

    @Test
    fun `only the items both sides changed need a choice`() {
        assertEquals(setOf("days:2026-11-09:note"), plan.conflicts.map { it.key }.toSet())
    }

    @Test
    fun `the summary covers bookings, activities, plans and lodging`() {
        val text = plan.changes.joinToString("\n") { "${it.category}: ${it.text}" }
        listOf("Gran Aventura boat ride: moved from", "Added: Itaipu Dam", "Garganta del Diablo walkway: description", "Mon 9 Nov",
            "lodging").forEach { assertTrue("missing '$it' in\n$text", it.lowercase() in text.lowercase()) }
    }

    @Test
    fun `a dropped suggestion I scheduled defaults to keep`() {
        val r = plan.removals.single()
        assertEquals("activities:isla-san-martin" to false, r.key to r.defaultRemove)
    }

    @Test
    fun `accepting the defaults keeps every personal change and applies the rest`() {
        val merged = Merge.apply(plan)
        assertEquals(myMondayNote, merged.day("2026-11-09")!!.note)
        assertEquals("jardin-picaflores", merged.day("2026-11-09")!!.plan.first().activityId) // r2's Monday plan, which I never touched
        assertTrue(merged.day("2026-11-08")!!.plan.any { it.activityId == "hito-tres-fronteras" })
        assertEquals("done", merged.day("2026-11-07")!!.plan[0].status)
        assertTrue(merged.activity(customId)!!.isCustom)
        assertEquals(customId, merged.day("2026-11-10")!!.plan.first().activityId)
        assertNotNull(merged.activity("isla-san-martin"))
        assertNull(merged.activity("la-aripuca"))
        assertEquals("Try the provoleta", merged.activity("feirinha")!!.userNote)
        assertTrue(merged.activity("feirinha")!!.isWontDo)
        assertEquals("10:30", merged.commitments.first { it.id == "boat-gran-aventura" }.start)
        assertNotNull(merged.activity("itaipu-dam"))
        assertEquals(2, merged.revision)
        assertTrue(TripReader.read(dev.tlong.traveler.model.TripJson.encode(merged)).ok)
    }

    @Test
    fun `choosing theirs and accepting a removal take effect`() {
        val merged = Merge.apply(plan, Merge.Decisions(takeTheirs = setOf("days:2026-11-09:note"), remove = setOf("activities:isla-san-martin")))
        assertEquals(incoming.day("2026-11-09")!!.note, merged.day("2026-11-09")!!.note)
        assertEquals("2026-11-08", merged.visit("v-hito-tres-fronteras")!!.date)
        assertEquals("13:00", merged.visit("v-garganta-del-diablo")!!.item.time)
        assertNull(merged.activity("isla-san-martin"))
        assertFalse("isla-san-martin" in merged.scheduledIds())
    }

    @Test
    fun `freshness flags newer, same and older files`() {
        assertEquals(Merge.Freshness.NEWER, plan.freshness)
        assertEquals(Merge.Freshness.UP_TO_DATE, Merge.freshness(base, Fixtures.iguazu))
        assertEquals(Merge.Freshness.OLDER, Merge.freshness(incoming, base))
    }

    @Test
    fun `an untouched trip takes a revision without questions`() {
        val p = Merge.plan(base, base, incoming)
        assertTrue(p.conflicts.isEmpty())
        assertEquals(incoming.normalized().days, Merge.apply(p).days)
    }

    @Test
    fun `my export coming back unchanged merges to the same plan`() {
        val exported = TripReader.read(Export.text(base, local)).trip!!
        val p = Merge.plan(base, local, exported)
        assertTrue(p.conflicts.isEmpty() && p.removals.isEmpty() && p.changes.isEmpty())
        assertEquals(local.normalized().days, Merge.apply(p).days)
        assertEquals(local.activities, Merge.apply(p).activities)
    }

    @Test
    fun `a booking added on the phone stays scheduled when other visits on the same day change`() {
        val (withBooking, id) = Edits.addBooking(local, "2026-11-08", "Macuco guided walk", "16:00", "18:30", null, null, "sendero-macuco")
        val merged = Merge.apply(Merge.plan(base, withBooking, incoming))
        assertEquals("sendero-macuco", merged.commitments.first { it.id == id }.activityId)
        assertEquals("16:00", merged.day("2026-11-08")!!.plan.single { it.activityId == "sendero-macuco" }.time)
    }

    @Test
    fun `a moved visit takes the incoming note without duplicating or losing completion`() {
        val id = "v-jardin-picaflores"
        val revised = incoming.copy(days = incoming.days.map { day ->
            day.copy(plan = day.plan.map { if (it.id == id) it.copy(note = "Check hours") else it })
        })
        val mine = Edits.move(local, Edits.ItemRef("2026-11-07", id), "2026-11-09", Slot.MORNING)
        val merged = Merge.apply(Merge.plan(base, mine, revised))
        val visit = merged.placementsOf("jardin-picaflores").single { it.item.id == id }
        assertEquals("2026-11-09", visit.date)
        assertEquals("Check hours", visit.item.note)
        assertEquals("done", visit.item.status)
        assertEquals(2, merged.placementsOf("jardin-picaflores").size)
    }

    @Test
    fun `moving one visit to two different dates produces a single decision`() {
        val ref = Edits.ItemRef("2026-11-07", "v-hito-tres-fronteras")
        val theirs = Edits.move(base, ref, "2026-11-09", Slot.EVENING)
        val p = Merge.plan(base, local, theirs)
        val key = p.conflicts.single().key
        assertEquals("visits:v-hito-tres-fronteras:date", key)
        assertEquals("2026-11-08", Merge.apply(p).placementsOf("hito-tres-fronteras").single().date)
        assertEquals("2026-11-09", Merge.apply(p, Merge.Decisions(takeTheirs = setOf(key))).placementsOf("hito-tres-fronteras").single().date)
    }

    @Test
    fun `two new reservations for a single visit require a choice and never double book`() {
        fun book(title: String) = Edits.addBooking(base, "2026-11-09", title, "18:30", null, null, null, "feirinha").first
        val p = Merge.plan(base, book("Market"), book("Guided visit"))
        val key = p.conflicts.single().key
        assertEquals("reservation:v-feirinha", key)
        assertEquals("Market", Merge.apply(p).commitments.single { it.visitId == "v-feirinha" }.title)
        assertEquals("Guided visit", Merge.apply(p, Merge.Decisions(takeTheirs = setOf(key))).commitments.single { it.visitId == "v-feirinha" }.title)
    }

    @Test
    fun `independent visits on an otherwise empty day survive alongside unplanned dates`() {
        val date = "2026-11-12"
        val mine = Edits.place(base, "feirinha", date, Slot.MORNING)
        val theirs = Edits.place(base, "feirinha", date, Slot.EVENING)
        val merged = Merge.apply(Merge.plan(base, mine, theirs))
        assertEquals(base.dates().map { it.toString() }, merged.days.map { it.date })
        assertEquals(mine.day(date)!!.plan + theirs.day(date)!!.plan, merged.day(date)!!.plan)
        assertTrue(merged.day("2026-11-13")!!.plan.isEmpty())
    }

    @Test
    fun `local change count reflects edits`() {
        assertEquals(0, Merge.localChangeCount(base, base.normalized()))
        // Three activities, one day note and five visits (including the deleted La Aripuca visit).
        assertEquals(9, Merge.localChangeCount(base, local))
        val moved = Edits.move(base, Edits.ItemRef("2026-11-07", "v-hito-tres-fronteras"), "2026-11-08", Slot.EVENING)
        assertEquals(1, Merge.localChangeCount(base, moved))
    }

    @Test
    fun `a link I added survives a revision that adds its own, and a link I deleted stays deleted`() {
        val sheet = Link("My sheet", "https://docs.google.com/spreadsheets/d/mine", "spreadsheet")
        val chat = Link("Planning chat", "https://claude.ai/chat/x", "chat")
        val dropped = base.links.first()
        val mine = Edits.setLink(Edits.setLink(base.normalized(), dropped, null), null, sheet)
        val theirs = incoming.copy(links = incoming.links + chat)
        val p = Merge.plan(base, mine, theirs)
        assertTrue(p.conflicts.none { it.field == "links" })
        assertEquals(theirs.links.filter { it.url != dropped.url } + sheet, Merge.apply(p).links)
    }

    @Test
    fun `a link I edited keeps my version, and a link the file dropped goes unless I edited it`() {
        val (sheet, chat) = base.links
        val renamedSheet = sheet.copy(label = "Budget")
        assertEquals(listOf(renamedSheet, chat), Merge.apply(Merge.plan(base, Edits.setLink(base.normalized(), sheet, renamedSheet), incoming)).links)
        val renamedChat = chat.copy(label = "Main chat")
        val dropsBoth = incoming.copy(links = emptyList())
        assertEquals(listOf(renamedChat), Merge.apply(Merge.plan(base, Edits.setLink(base.normalized(), chat, renamedChat), dropsBoth)).links)
    }
}
