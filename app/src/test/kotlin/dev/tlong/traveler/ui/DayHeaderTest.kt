package dev.tlong.traveler.ui

import androidx.compose.material3.Surface
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import dev.tlong.traveler.Fixtures
import dev.tlong.traveler.data.Forecast
import dev.tlong.traveler.domain.WorkPlan
import dev.tlong.traveler.domain.arriveDate
import dev.tlong.traveler.domain.label
import dev.tlong.traveler.domain.stay
import dev.tlong.traveler.ui.stay.ItineraryDay
import dev.tlong.traveler.ui.stay.StayWeather
import dev.tlong.traveler.ui.theme.TravelerTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp")
class DayHeaderTest {
    @get:Rule val compose = createComposeRule()
    private val trip = Fixtures.trip("demo.trip.json")
    private val stay = trip.stay("palermo")!!
    private val date = stay.arriveDate
    private var opened = false

    private fun render(weather: StayWeather, dark: Boolean) {
        compose.setContent {
            TravelerTheme(dark) {
                Surface {
                    ItineraryDay(trip, stay, WorkPlan(), weather, date, false, false, { opened = true }, {})
                }
            }
        }
    }

    @Test fun seasonalWeatherLeavesTheWholeHeaderTappable() {
        render(StayWeather(null), dark = false)
        compose.onNodeWithText("Typical").performClick()
        compose.runOnIdle { assertTrue(opened) }
    }

    @Test fun forecastRequiresConfirmationAndDateStillOpensDay() {
        val weather = StayWeather(date..date)
        render(weather, dark = true)
        compose.onNodeWithText("Typical · Forecast").performClick()
        compose.runOnIdle {
            assertTrue(weather.prompt)
            assertEquals(0, weather.requests)
            assertFalse(opened)
            weather.days = mapOf(date to Forecast(23.0, 11.0, 2, 35))
        }
        compose.onNodeWithText("35%", substring = true).assertExists()
        compose.onNodeWithText(date.label()).performClick()
        compose.runOnIdle { assertTrue(opened) }
    }
}
