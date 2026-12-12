package dev.tlong.traveler.ui.day

import androidx.compose.runtime.remember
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
class DayToolsTest {
    @get:Rule val compose = createComposeRule()
    private val db = TravelerDatabase.inMemory(ApplicationProvider.getApplicationContext())
    @After fun close() = db.close()

    @Test fun dayOptionsLight() = checkOptions(false)
    @Test fun dayOptionsDark() = checkOptions(true)

    private fun checkOptions(dark: Boolean) {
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
                DayTools(session, trip, LocalDate.parse("2027-10-19"), "v-ride-along") {}
            }
        }
        compose.onNodeWithText("Conflicts").assertExists()
        compose.onNodeWithText("If it rains").assertExists()
        compose.onNodeWithText("Nearby").performClick()
        compose.onNodeWithText("My location").assertExists()
        compose.onNodeWithText("Route").performClick()
        compose.onNodeWithText("Directions ↗").assertExists()
        compose.onNodeWithText("Plan").performClick()
        compose.onNodeWithText("Fill a gap").assertExists()
    }
}
