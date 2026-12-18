package ru.vox.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenMeteoWeatherParserTest {

    @Test
    fun parseGeocoding_readsFirstHit() {
        val body = """
            {"results":[{"id":1,"name":"Санкт-Петербург","latitude":59.94,"longitude":30.31,"country":"Россия","admin1":"Санкт-Петербург"}]}
        """.trimIndent()
        val hit = OpenMeteoWeatherParser.parseGeocoding(body)
        assertNotNull(hit)
        assertEquals("Санкт-Петербург", hit!!.name)
        assertEquals(59.94, hit.latitude, 0.001)
        assertEquals(30.31, hit.longitude, 0.001)
    }

    @Test
    fun parseGeocoding_emptyResults() {
        assertNull(OpenMeteoWeatherParser.parseGeocoding("""{"results":[]}"""))
        assertNull(OpenMeteoWeatherParser.parseGeocoding("not-json"))
    }

    @Test
    fun parseForecast_buildsSnapshot() {
        val body = """
            {
              "current": {
                "temperature_2m": 12.3,
                "apparent_temperature": 10.1,
                "relative_humidity_2m": 55,
                "weather_code": 2,
                "wind_speed_10m": 14.5
              },
              "daily": {
                "temperature_2m_max": [15.0],
                "temperature_2m_min": [8.0]
              }
            }
        """.trimIndent()
        val snap = OpenMeteoWeatherParser.parseForecast(body, "Казань")
        assertNotNull(snap)
        assertEquals("Казань", snap!!.city)
        assertEquals(12.3, snap.temperatureC, 0.01)
        assertEquals(10.1, snap.feelsLikeC!!, 0.01)
        assertEquals(2, snap.weatherCode)
        assertEquals(14.5, snap.windKmh!!, 0.01)
        assertEquals(55, snap.humidityPercent)
        assertEquals(8.0, snap.tempMinC!!, 0.01)
        assertEquals(15.0, snap.tempMaxC!!, 0.01)
        val spoken = WeatherSummaryFormatter.format(snap)
        assertTrue(spoken.contains("Казань"))
        assertTrue(spoken.contains("облачность") || spoken.contains("переменная"))
    }

    @Test
    fun parseIpGeo_geojsAndIpwho() {
        val geojs = """{"city":"Moscow","latitude":"55.75","longitude":"37.61","country":"Russia"}"""
        assertEquals("Moscow", OpenMeteoWeatherParser.parseIpGeoCity(geojs))
        val coords = OpenMeteoWeatherParser.parseIpGeoCoords(geojs)
        assertNotNull(coords)
        assertEquals(55.75, coords!!.first, 0.01)
        assertEquals(37.61, coords.second, 0.01)

        val ipwho = """{"success":true,"city":"Sochi","latitude":43.6,"longitude":39.7}"""
        assertEquals("Sochi", OpenMeteoWeatherParser.parseIpGeoCity(ipwho))
        assertEquals(43.6, OpenMeteoWeatherParser.parseIpGeoCoords(ipwho)!!.first, 0.01)
    }
}
