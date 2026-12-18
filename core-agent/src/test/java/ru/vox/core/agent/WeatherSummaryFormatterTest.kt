package ru.vox.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherSummaryFormatterTest {

    @Test
    fun wmoCodes_areRussian() {
        assertEquals("ясно", WeatherCodes.describeRu(0))
        assertEquals("пасмурно", WeatherCodes.describeRu(3))
        assertEquals("небольшой дождь", WeatherCodes.describeRu(61))
        assertEquals("гроза", WeatherCodes.describeRu(95))
        assertTrue(WeatherCodes.describeRu(123).contains("123"))
    }

    @Test
    fun format_includesCityTempAndExtras() {
        val text = WeatherSummaryFormatter.format(
            WeatherSummaryFormatter.Snapshot(
                city = "Москва",
                temperatureC = -2.4,
                feelsLikeC = -6.0,
                weatherCode = 71,
                windKmh = 18.0,
                humidityPercent = 84,
                tempMinC = -5.0,
                tempMaxC = 1.0,
            ),
        )
        assertTrue(text.contains("Москва"))
        assertTrue(text.contains("-2°C") || text.contains("-2"))
        assertTrue(text.contains("снег"))
        assertTrue(text.contains("Ветер"))
        assertTrue(text.contains("Влажность 84%"))
        assertTrue(text.contains("Сегодня"))
        assertFalse(text.contains("{"))
    }

    @Test
    fun formatTemp_addsPlusForWarm() {
        assertEquals("+21°C", WeatherSummaryFormatter.formatTemp(20.6))
        assertEquals("0°C", WeatherSummaryFormatter.formatTemp(0.2))
        assertEquals("-3°C", WeatherSummaryFormatter.formatTemp(-2.6))
    }
}
