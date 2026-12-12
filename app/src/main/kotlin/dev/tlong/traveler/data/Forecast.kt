package dev.tlong.traveler.data

import dev.tlong.traveler.model.Place
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import kotlin.math.roundToInt
import kotlinx.serialization.json.*

internal data class Forecast(val high: Double, val low: Double, val code: Int, val rain: Int?) {
    val glyph get() = when (code) {
        0 -> "☀️"
        1, 2 -> "🌤️"
        3 -> "☁️"
        45, 48 -> "🌫️"
        in 51..67, in 80..82 -> "🌧️"
        in 71..77, 85, 86 -> "❄️"
        95, 96, 99 -> "⛈️"
        else -> ""
    }
}

// Keep the provider's local dates. Missing measurements must never shift the remaining days.
internal fun parseForecast(text: String): Map<LocalDate, Forecast> {
    val daily = Json.parseToJsonElement(text).jsonObject.getValue("daily").jsonObject
    fun number(key: String, i: Int) = daily[key]?.jsonArray?.getOrNull(i)?.jsonPrimitive?.doubleOrNull?.takeIf { it.isFinite() }
    return daily.getValue("time").jsonArray.mapIndexedNotNull { i, day ->
        val high = number("temperature_2m_max", i) ?: return@mapIndexedNotNull null
        val low = number("temperature_2m_min", i) ?: return@mapIndexedNotNull null
        val code = number("weather_code", i) ?: return@mapIndexedNotNull null
        LocalDate.parse(day.jsonPrimitive.content) to Forecast(high, low, code.toInt(), number("precipitation_probability_max", i)?.toInt())
    }.toMap()
}

/** Called on IO. Reading the cache never starts a request. */
internal fun loadForecast(dir: File, place: Place, fetch: Boolean): Map<LocalDate, Forecast> {
    fun rounded(value: Double) = (value * 100).roundToInt() / 100.0
    val lat = rounded(place.lat ?: return emptyMap())
    val lng = rounded(place.lng ?: return emptyMap())
    val file = File(dir, "weather-$lat-$lng.json")
    if (!fetch) {
        if (System.currentTimeMillis() - file.lastModified() !in 0L..12 * 3600000L) return emptyMap()
        return parseForecast(file.readText())
    }
    val url = URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lng&timezone=auto&forecast_days=16" +
        "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max")
    val connection = url.openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 6000
        connection.readTimeout = 8000
        val text = connection.inputStream.bufferedReader().use { it.readText() }
        val result = parseForecast(text)
        if (result.isNotEmpty()) runCatching { file.writeText(text) }
        return result
    } finally {
        connection.disconnect()
    }
}
