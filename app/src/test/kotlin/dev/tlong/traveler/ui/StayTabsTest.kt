package dev.tlong.traveler.ui

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import dev.tlong.traveler.ui.activity.EditActivityDialog
import org.junit.Assert.assertEquals
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import dev.tlong.traveler.Fixtures
import dev.tlong.traveler.data.TravelerDatabase
import dev.tlong.traveler.data.TripSession
import dev.tlong.traveler.data.TripStore
import dev.tlong.traveler.domain.stay
import dev.tlong.traveler.ui.stay.StayContent
import dev.tlong.traveler.ui.theme.TravelerTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp")
class StayTabsTest {
    @get:Rule val compose = createComposeRule()
    private val db = TravelerDatabase.inMemory(ApplicationProvider.getApplicationContext())

    @After fun close() = db.close()

    @Test fun stayLengthOnlyOnItineraryLight() = checkTabs(false)
    @Test fun stayLengthOnlyOnItineraryDark() = checkTabs(true)

    @Test fun saveActivityDetailsTogether() {
        val activity = Fixtures.trip("demo.trip.json").activities.first().copy(booking = null)
        var saved = activity
        var reserve: Boolean? = null
        compose.setContent {
            TravelerTheme(false) {
                EditActivityDialog(activity, false, {}) { edit, needed -> saved = edit; reserve = needed }
            }
        }
        compose.onNodeWithText("Needs a reservation").performClick()
        compose.onNodeWithText("Link").performTextReplacement("https://example.org")
        compose.onNodeWithText("Location").performTextReplacement("Plaza de Mayo")
        compose.onNodeWithText("Save").performClick()
        compose.runOnIdle {
            assertEquals(true, reserve)
            assertEquals("https://example.org", saved.url)
            assertEquals("Plaza de Mayo", saved.place?.query)
        }
    }

    private fun checkTabs(dark: Boolean) {
        val trip = Fixtures.trip("demo.trip.json")
        val store = TripStore(db.trips())
        val stored = runBlocking {
            store.importNew(trip)
            store.load(trip.id)!!
        }
        compose.setContent {
            val scope = rememberCoroutineScope()
            val session = remember { TripSession(stored, store, scope) }
            TravelerTheme(dark) {
                StayContent(session, trip, trip.stay("palermo")!!, 1, Navigator(rememberNavController()))
            }
        }
        compose.onNodeWithText("STAY").assertExists()
        compose.onNodeWithText("2 nights").assertDoesNotExist()
        compose.onNodeWithContentDescription("New entry").assertExists()
        compose.onNodeWithContentDescription("Sort by ", substring = true).performClick()
        compose.onNodeWithText("Shortest").performClick()
        compose.onNodeWithContentDescription("Sort by Shortest").assertExists()
        compose.onNodeWithText("Itinerary").performClick()
        compose.onNodeWithContentDescription("New entry").assertDoesNotExist()
        compose.onNodeWithText("2 nights").performClick()
        compose.onNodeWithContentDescription("One night more").performClick()
        compose.onNodeWithText("3 nights").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("2 nights").assertExists()
        compose.onNodeWithText("Activities (", substring = true).performClick()
        compose.onNodeWithText("STAY").assertExists()
        compose.onNodeWithText("2 nights").assertDoesNotExist()
    }
}
