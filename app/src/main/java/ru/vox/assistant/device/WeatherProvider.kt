package ru.vox.assistant.device

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import ru.vox.core.agent.OpenMeteoWeatherParser
import ru.vox.core.agent.ToolResult
import ru.vox.core.agent.WeatherSummaryFormatter
import ru.vox.core.debug.VoxDebugLog

/**
 * Fetches current weather via Open-Meteo (no API key) with IP / last-known location fallbacks.
 */
class WeatherProvider(
    private val context: Context,
    private val client: OkHttpClient = defaultClient(),
    private val prefsName: String = PREFS_NAME,
) {
    private val prefs by lazy {
        context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    }

    suspend fun getWeather(cityQuery: String?): ToolResult = withContext(Dispatchers.IO) {
        try {
            val resolved = resolvePlace(cityQuery?.trim()?.takeIf { it.isNotBlank() })
                ?: return@withContext ToolResult.Err(
                    "Не удалось определить город. Назовите город, например «погода в Москве».",
                )
            val forecastUrl = FORECAST_BASE.toHttpUrl().newBuilder()
                .addQueryParameter("latitude", resolved.latitude.toString())
                .addQueryParameter("longitude", resolved.longitude.toString())
                .addQueryParameter("current", CURRENT_FIELDS)
                .addQueryParameter("daily", "temperature_2m_max,temperature_2m_min")
                .addQueryParameter("timezone", "auto")
                .addQueryParameter("forecast_days", "1")
                .addQueryParameter("wind_speed_unit", "kmh")
                .build()
            val body = httpGet(forecastUrl.toString())
                ?: return@withContext ToolResult.Err("Нет сети или Open-Meteo недоступен.")
            val snapshot = OpenMeteoWeatherParser.parseForecast(body, resolved.displayName)
                ?: return@withContext ToolResult.Err("Не удалось разобрать ответ о погоде.")
            rememberCity(resolved.displayName)
            ToolResult.Ok(WeatherSummaryFormatter.format(snapshot))
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "get_weather failed: ${t.message}")
            ToolResult.Err("Не удалось получить погоду: ${t.message ?: t.javaClass.simpleName}")
        }
    }

    private data class Place(
        val displayName: String,
        val latitude: Double,
        val longitude: Double,
    )

    private fun resolvePlace(cityQuery: String?): Place? {
        if (!cityQuery.isNullOrBlank()) {
            geocodeCity(cityQuery)?.let { return it }
        }
        lastKnownDeviceLocation()?.let { loc ->
            val label = rememberedCity() ?: "вашем районе"
            return Place(label, loc.latitude, loc.longitude)
        }
        rememberedCity()?.let { saved ->
            geocodeCity(saved)?.let { return it }
        }
        return resolveByIp()
    }

    private fun geocodeCity(query: String): Place? {
        val url = GEOCODE_BASE.toHttpUrl().newBuilder()
            .addQueryParameter("name", query)
            .addQueryParameter("count", "1")
            .addQueryParameter("language", "ru")
            .addQueryParameter("format", "json")
            .build()
        val body = httpGet(url.toString()) ?: return null
        val hit = OpenMeteoWeatherParser.parseGeocoding(body) ?: return null
        return Place(hit.name, hit.latitude, hit.longitude)
    }

    private fun resolveByIp(): Place? {
        for (endpoint in IP_GEO_URLS) {
            val body = httpGet(endpoint) ?: continue
            val coords = OpenMeteoWeatherParser.parseIpGeoCoords(body)
            val city = OpenMeteoWeatherParser.parseIpGeoCity(body) ?: "вашем городе"
            if (coords != null) {
                return Place(city, coords.first, coords.second)
            }
        }
        return null
    }

    private fun lastKnownDeviceLocation(): Location? {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!fine && !coarse) return null
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        val providers = listOf(
            LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
        )
        return providers.mapNotNull { provider ->
            runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }
    }

    private fun rememberedCity(): String? =
        prefs.getString(KEY_LAST_CITY, null)?.takeIf { it.isNotBlank() }

    private fun rememberCity(city: String) {
        val trimmed = city.trim()
        if (trimmed.isEmpty() || trimmed == "вашем городе" || trimmed == "вашем районе") return
        prefs.edit().putString(KEY_LAST_CITY, trimmed).apply()
    }

    private fun httpGet(url: String): String? {
        return try {
            val request = Request.Builder().url(url).get().header("Accept", "application/json").build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    VoxDebugLog.w(TAG, "HTTP ${response.code} for $url")
                    return null
                }
                response.body?.string()
            }
        } catch (t: Throwable) {
            VoxDebugLog.w(TAG, "GET failed $url: ${t.message}")
            null
        }
    }

    companion object {
        private const val TAG = "Weather"
        private const val PREFS_NAME = "vox_weather"
        private const val KEY_LAST_CITY = "last_city"
        private const val FORECAST_BASE = "https://api.open-meteo.com/v1/forecast"
        private const val GEOCODE_BASE = "https://geocoding-api.open-meteo.com/v1/search"
        private const val CURRENT_FIELDS =
            "temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m"
        private val IP_GEO_URLS = listOf(
            "https://get.geojs.io/v1/ip/geo.json",
            "https://ipwho.is/",
        )

        fun defaultClient(): OkHttpClient =
            OkHttpClient.Builder()
                .connectTimeout(4, TimeUnit.SECONDS)
                .readTimeout(6, TimeUnit.SECONDS)
                .callTimeout(8, TimeUnit.SECONDS)
                .build()
    }
}
