package dev.tlong.traveler.ui.wallet

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import dev.tlong.traveler.Fixtures
import dev.tlong.traveler.ui.theme.TravelerTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp")
class ReservationWalletTest {
    @get:Rule val compose = createComposeRule()

    @Test fun tomorrowOpensAtBookedBoatInDarkMode() {
        val trip = Fixtures.trip("demo.trip.json")
        compose.setContent { TravelerTheme(dark = true) { ReservationWallet(trip, "2027-10-23") {} } }
        compose.waitUntil(5000) {
            compose.onAllNodes(androidx.compose.ui.test.hasText("HS-20931")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Attach trip ticket").assertExists()
        compose.onNodeWithText("HS-20931").assertExists()
    }

    @Test fun emptyWalletCanStillAttachTickets() {
        val trip = Fixtures.trip("minimal.trip.json")
        compose.setContent { TravelerTheme(dark = false) { ReservationWallet(trip, null) {} } }
        compose.waitUntil(5000) {
            compose.onAllNodes(androidx.compose.ui.test.hasText("No saved tickets or confirmations.")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Attach trip ticket").assertExists()
    }
}
