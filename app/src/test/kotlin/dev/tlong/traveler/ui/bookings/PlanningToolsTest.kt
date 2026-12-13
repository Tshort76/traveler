package dev.tlong.traveler.ui.bookings

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import dev.tlong.traveler.Fixtures
import dev.tlong.traveler.domain.bookables
import dev.tlong.traveler.domain.money
import dev.tlong.traveler.domain.start
import dev.tlong.traveler.domain.stay
import dev.tlong.traveler.ui.theme.TravelerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w360dp-h800dp")
class PlanningToolsTest {
    @get:Rule val compose = createComposeRule()
    private val trip = Fixtures.trip("demo.trip.json")

    @Test fun statusMenuSelectsAnyStateDirectly() {
        val filter = mutableStateOf<Boolean?>(null)
        compose.setContent {
            TravelerTheme(dark = false) {
                BookingStatusFilter(filter.value) { filter.value = it }
            }
        }
        compose.onNodeWithText("All").performClick()
        compose.onNodeWithText("Open").performClick()
        compose.runOnIdle { org.junit.Assert.assertEquals(false, filter.value) }
        compose.onNodeWithText("Open").performClick()
        compose.onNodeWithText("Booked").performClick()
        compose.runOnIdle { org.junit.Assert.assertEquals(true, filter.value) }
        compose.onNodeWithText("Booked").performClick()
        compose.onNodeWithText("All").performClick()
        compose.runOnIdle { org.junit.Assert.assertNull(filter.value) }
    }

    @Test fun roomQuotesToggleBetweenStayTotalAndNightlyRate() {
        compose.setContent {
            TravelerTheme(dark = false) {
                LodgingComparison(trip, trip.stay("madryn")!!, {}, {}, {})
            }
        }
        compose.onNodeWithText(money(405.0, "USD")).assertExists()
        compose.onNodeWithText("Per night").performClick()
        compose.onNodeWithText(money(135.0, "USD")).assertExists()
        compose.onAllNodesWithText("☆").onFirst().performClick()
        compose.onNodeWithText("★ Saved").performClick()
        compose.onNodeWithText("Hotel Costanera Sur").assertExists()
        compose.onNodeWithText("Posada del Golfo").assertDoesNotExist()
    }

    @Test fun spendingAndOutstandingTasksAreSeparateViews() {
        val planned = trip.bookables().filterNot { it.unplanned }
        compose.setContent {
            TravelerTheme(dark = true) {
                PlanningTools(trip, planned, trip.start.minusDays(1), { _, _ -> }, {})
            }
        }
        compose.onNodeWithText("Tomorrow ·", substring = true).performClick()
        compose.onNodeWithText("Still to book").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Budget ›").performClick()
        compose.onNodeWithText("Trip budget").assertExists()
        compose.onAllNodesWithText("Paid").onFirst().assertExists()
    }
}
