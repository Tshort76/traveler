package dev.tlong.traveler.ui.stay

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import dev.tlong.traveler.data.Forecast
import dev.tlong.traveler.data.loadForecast
import dev.tlong.traveler.model.Climate
import dev.tlong.traveler.model.Stay
import dev.tlong.traveler.ui.common.ClimateLabel
import dev.tlong.traveler.ui.common.degrees
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class StayWeather(val range: ClosedRange<LocalDate>?) {
    var days by mutableStateOf(emptyMap<LocalDate, Forecast>())
    var requests by mutableIntStateOf(0)
    var loading by mutableStateOf(false)
    var prompt by mutableStateOf(false)
    var failed by mutableStateOf(false)
}

@Composable
internal fun rememberStayWeather(stay: Stay, dates: List<LocalDate>, today: LocalDate): StayWeather {
    val place = stay.place?.takeIf { it.hasCoordinates } ?: stay.lodging?.place?.takeIf { it.hasCoordinates }
    val state = remember(place, dates, today) {
        val range = today..today.plusDays(15)
        StayWeather(range.takeIf { place != null && dates.any { it in range } })
    }
    if (place == null || state.range == null) return state
    val dir = LocalContext.current.cacheDir
    LaunchedEffect(state, state.requests) {
        val fetch = state.requests > 0
        state.loading = fetch
        val result = withContext(Dispatchers.IO) { runCatching { loadForecast(dir, place, fetch) }.getOrDefault(emptyMap()) }
        if (result.isNotEmpty()) state.days = result
        if (fetch) {
            state.failed = dates.none { it in result }
            state.prompt = state.failed
            state.loading = false
        }
    }
    if (state.prompt) {
        val uri = LocalUriHandler.current
        AlertDialog(
            onDismissRequest = { state.prompt = false },
            title = { Text(if (state.failed) "Forecast unavailable" else "Daily forecast") },
            text = {
                Column {
                    Text("Get up to 16 days of weather for ${stay.name}. Only rounded coordinates are sent. Forecasts are cached for 12 hours.")
                    TextButton(onClick = { uri.openUri("https://open-meteo.com/") }) { Text("Weather by Open-Meteo ↗") }
                }
            },
            confirmButton = {
                TextButton(onClick = { state.prompt = false; state.requests++ }) {
                    Text(if (state.failed) "Retry" else if (state.days.isEmpty()) "Get forecast" else "Refresh")
                }
            },
            dismissButton = { TextButton(onClick = { state.prompt = false }) { Text("Cancel") } },
        )
    }
    return state
}

@Composable
internal fun DayWeather(weather: StayWeather, date: LocalDate, climate: Climate?) {
    val available = weather.range?.contains(date) == true
    val forecast = weather.days[date]
    if (!available && climate == null) return
    val action = if (available) Modifier.clickable(enabled = !weather.loading) { weather.prompt = true } else Modifier
    Column(action.heightIn(min = 48.dp), horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.Center) {
        if (forecast != null) {
            val rain = forecast.rain?.let { "  💧$it%" }.orEmpty()
            Text("${forecast.glyph}  ${degrees(forecast.high)} / ${degrees(forecast.low)}$rain", style = MaterialTheme.typography.labelLarge)
        } else if (climate != null) ClimateLabel(climate)
        val caption = when {
            available && weather.loading -> "Updating…"
            forecast != null -> "Open-Meteo"
            available && climate != null -> "Typical · Forecast"
            available -> "☁️ Forecast"
            else -> "Typical"
        }
        Text(caption, style = MaterialTheme.typography.labelSmall,
            color = if (available) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
