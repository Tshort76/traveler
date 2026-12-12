package dev.tlong.traveler.data

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ForecastTest {
    @Test fun missingMeasurementsDoNotShiftDates() {
        val days = parseForecast("""{"daily":{
            "time":["2027-01-01","2027-01-02","2027-01-03"],
            "temperature_2m_max":[21,null,23],"temperature_2m_min":[10,11,12],
            "weather_code":[65,2,0],"precipitation_probability_max":[80,20,null]
        }}""")
        val start = LocalDate.parse("2027-01-01")
        assertEquals(Forecast(21.0, 10.0, 65, 80), days[start])
        assertNull(days[start.plusDays(1)])
        assertEquals(Forecast(23.0, 12.0, 0, null), days[start.plusDays(2)])
    }
}
