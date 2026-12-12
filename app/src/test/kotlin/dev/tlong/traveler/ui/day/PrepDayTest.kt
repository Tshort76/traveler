package dev.tlong.traveler.ui.day

import androidx.compose.runtime.remember
import androidx.navigation.compose.rememberNavController
import dev.tlong.traveler.ui.Navigator
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import dev.tlong.traveler.Fixtures
import dev.tlong.traveler.data.TravelerDatabase
import dev.tlong.traveler.data.TripSession
import dev.tlong.traveler.data.TripStore
import dev.tlong.traveler.ui.theme.TravelerTheme
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp")
class PrepDayTest {
    @get:Rule val compose = createComposeRule()
    private val db = TravelerDatabase.inMemory(ApplicationProvider.getApplicationContext())
    @After fun close() = db.close()

    @Test fun preparationLight() = checkPreparation(false)
    @Test fun preparationDark() = checkPreparation(true)

    private fun checkPreparation(dark: Boolean) {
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
                PrepDay(session, trip, LocalDate.parse("2027-10-23"), Navigator(rememberNavController())) {}
            }
        }
        compose.onNodeWithText("07:20").assertExists()
        compose.onNodeWithText("09:00").assertExists()
        compose.onNodeWithText("HS-20931").assertExists()
        compose.onNodeWithText("Edit estimate  ›").performClick()
        compose.onNodeWithText("Departure estimate").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Wallet").performClick()
        compose.onNodeWithText("Reservation wallet").assertExists()
    }
}
