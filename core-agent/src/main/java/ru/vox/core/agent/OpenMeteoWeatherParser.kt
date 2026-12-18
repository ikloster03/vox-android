package ru.vox.core.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Parses Open-Meteo forecast + geocoding JSON into [WeatherSummaryFormatter.Snapshot].
 */
object OpenMeteoWeatherParser {

    private val json = Json { ignoreUnknownKeys = true }

    data class GeoHit(
        val name: String,
        val latitude: Double,
        val longitude: Double,
        val country: String? = null,
        val admin1: String? = null,
    )

    fun parseGeocoding(body: String): GeoHit? {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject
            ?: return null
        val results = root["results"]?.jsonArray ?: return null
        val first = results.firstOrNull()?.jsonObject ?: return null
        val name = first["name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: return null
        val lat = first["latitude"]?.jsonPrimitive?.doubleOrNull ?: return null
        val lon = first["longitude"]?.jsonPrimitive?.doubleOrNull ?: return null
        return GeoHit(
            name = name,
            latitude = lat,
            longitude = lon,
            country = first["country"]?.jsonPrimitive?.content,
            admin1 = first["admin1"]?.jsonPrimitive?.content,
        )
    }

    fun parseForecast(
        body: String,
        city: String,
    ): WeatherSummaryFormatter.Snapshot? {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject
            ?: return null
        val current = root["current"]?.jsonObject ?: return null
        val temperature = current["temperature_2m"]?.jsonPrimitive?.doubleOrNull ?: return null
        val weatherCode = current["weather_code"]?.jsonPrimitive?.intOrNull
            ?: current["weathercode"]?.jsonPrimitive?.intOrNull
            ?: return null
        val feels = current["apparent_temperature"]?.jsonPrimitive?.doubleOrNull
        val wind = current["wind_speed_10m"]?.jsonPrimitive?.doubleOrNull
        val humidity = current["relative_humidity_2m"]?.jsonPrimitive?.intOrNull

        var min: Double? = null
        var max: Double? = null
        val daily = root["daily"]?.jsonObject
        if (daily != null) {
            min = daily["temperature_2m_min"]?.jsonArray
                ?.firstOrNull()
                ?.jsonPrimitive
                ?.doubleOrNull
            max = daily["temperature_2m_max"]?.jsonArray
                ?.firstOrNull()
                ?.jsonPrimitive
                ?.doubleOrNull
        }

        return WeatherSummaryFormatter.Snapshot(
            city = city,
            temperatureC = temperature,
            feelsLikeC = feels,
            weatherCode = weatherCode,
            windKmh = wind,
            humidityPercent = humidity,
            tempMinC = min,
            tempMaxC = max,
        )
    }

    /** IP geo JSON from geojs.io / ipwho.is style payloads. */
    fun parseIpGeoCity(body: String): String? {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject
            ?: return null
        val city = root["city"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
        if (!city.isNullOrBlank()) return city
        return root["region"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() }
    }

    fun parseIpGeoCoords(body: String): Pair<Double, Double>? {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject
            ?: return null
        val lat = root["latitude"]?.jsonPrimitive?.doubleOrNull
            ?: root["lat"]?.jsonPrimitive?.doubleOrNull
            ?: return null
        val lon = root["longitude"]?.jsonPrimitive?.doubleOrNull
            ?: root["lon"]?.jsonPrimitive?.doubleOrNull
            ?: return null
        return lat to lon
    }
}
