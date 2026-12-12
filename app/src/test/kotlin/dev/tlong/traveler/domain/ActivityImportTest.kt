package dev.tlong.traveler.domain

import dev.tlong.traveler.Fixtures
import dev.tlong.traveler.model.PlanItem
import dev.tlong.traveler.model.ActivityFile
import dev.tlong.traveler.model.FileDay
import dev.tlong.traveler.model.TripReader
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ActivityImportTest {
    private val demo = Fixtures.trip("demo.trip.json").normalized()
    private val file = TripReader.readActivities(Fixtures.text("demo.activities.json")).file!!
    private val before = LocalDate.of(2027, 9, 1)

    @Test
    fun `each activity joins the stay it names by id or name, a duplicate is skipped, an unknown stay takes the fallback`() {
        val plan = ActivityImport.plan(demo, file, fallbackStayId = "palermo", today = before)
        assertEquals(
            listOf("punta-tombo" to "madryn", "feria-san-telmo" to "san-telmo", "tigre-delta" to "palermo"),
            plan.add.map { it.id to it.stayId },
        )
        assertEquals(listOf("Palermo Soho"), plan.skipped.map { it.name })
        assertEquals(setOf("tigre-delta"), plan.unmatched)
    }

    @Test
    fun `a file's day keeps what was done, booked or the traveler's own, and replaces the rest`() {
        for (id in listOf("bosques-palermo", "ride-along", "don-julio", "valdes-whales")) {
            assertEquals(id, true, ActivityImport.keeps(demo, demo.visit("v-$id")!!.item))
        }
        assertEquals(false, ActivityImport.keeps(demo, demo.visit("v-avenida-alvear")!!.item))
        assertEquals(false, ActivityImport.keeps(demo, PlanItem("don-julio", "evening", id = "second-dinner")))
    }

    @Test
    fun `upsert by visit id moves one occurrence and appends another without replacing other plans`() {
        val date = "2027-10-19"
        val visit = demo.visit("v-madryn-rambla")!!.item
        val patch = ActivityFile(days = listOf(FileDay(date, listOf(
            PlanItem(visit.activityId, "morning", "09:00", id = visit.id),
            PlanItem(visit.activityId, "evening", id = "new-walk"),
        ))))
        val plan = ActivityImport.plan(demo, patch, null, before)
        val updated = ActivityImport.applyDays(demo, plan.days)
        assertEquals(demo.day(date)!!.plan.size + 2, updated.day(date)!!.plan.size)
        assertEquals(visit.copy(slot = "morning", time = "09:00"), updated.visit(visit.id)!!.item)
        assertEquals(2, updated.placementsOf(visit.activityId).count { it.date == date })
        assertEquals(3, updated.placementsOf(visit.activityId).size)
        assertEquals(updated, ActivityImport.applyDays(updated, ActivityImport.plan(updated, patch, null, before).days))
    }

    @Test
    fun `invalid references cannot clear a slot and valid replacements preserve protected visits`() {
        val date = "2027-10-19"
        val new = PlanItem("el-ateneo", "afternoon", id = "new-visit")
        fun patch(item: PlanItem) = ActivityImport.plan(
            demo, ActivityFile(days = listOf(FileDay(date, listOf(item), "replace", "afternoon"))), null, before,
        ).days
        assertEquals(emptyList<ActivityImport.DayChange>(), patch(new.copy(activityId = "no-such-activity")))
        assertEquals(emptyList<ActivityImport.DayChange>(), patch(new.copy(id = "v-el-ateneo")))
        val change = patch(new)
        assertEquals(null, change.single().selected(setOf("el-ateneo")))
        val updated = ActivityImport.applyDays(demo, change)
        assertEquals(setOf("v-ride-along", "new-visit", "v-el-ateneo"), updated.day(date)!!.plan.map { it.id }.toSet())
        val repeat = ActivityFile(days = listOf(FileDay(date, listOf(new), "replace", "afternoon")))
        assertEquals(updated, ActivityImport.applyDays(updated, ActivityImport.plan(updated, repeat, null, before).days))
        assertEquals(demo.days.filterNot { it.date == date }, updated.days.filterNot { it.date == date })
    }

    @Test
    fun `a file's day plans a duplicate as the existing activity and replaces that date's suggestions`() {
        val plan = ActivityImport.plan(demo, file, fallbackStayId = "palermo", today = before)
        assertEquals(listOf("palermo-soho"), plan.days.first { it.date == "2027-10-19" }.items.map { it.activityId })
        val after = ActivityImport.applyDays(demo.copy(activities = demo.activities + plan.add), plan.days)
        assertEquals(setOf("ride-along", "palermo-soho"), after.day("2027-10-19")!!.plan.map { it.activityId }.toSet())
        assertEquals(listOf("punta-tombo" to "07:30"), after.day("2027-10-24")!!.plan.map { it.activityId to it.time })
    }

    @Test
    fun `a city visited twice matches the visit still to come`() {
        val during = LocalDate.of(2027, 10, 21)
        assertEquals("palermo", ActivityImport.stayFor(demo, "buenos-aires", before)?.id)
        assertEquals("san-telmo", ActivityImport.stayFor(demo, "buenos-aires", during)?.id)
    }

    @Test
    fun `a taken id is renamed, never overwritten`() {
        val taken = demo.copy(activities = demo.activities + demo.activities.first().copy(id = "punta-tombo", name = "Something else"))
        val plan = ActivityImport.plan(taken, file, null, before)
        assertEquals("punta-tombo-2", plan.add.first { it.name == "Punta Tombo penguin colony" }.id)
    }

    @Test
    fun `without a trip id the trip whose stays fit wins`() {
        val other = Fixtures.iguazu
        assertEquals(demo.id, ActivityImport.pickTrip(file, listOf(other, demo), before)?.id)
    }
}
