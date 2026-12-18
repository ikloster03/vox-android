package ru.vox.core.agent

import kotlin.math.roundToInt

/**
 * Builds a spoken Russian weather summary from structured forecast fields.
 */
object WeatherSummaryFormatter {

    data class Snapshot(
        val city: String,
        val temperatureC: Double,
        val feelsLikeC: Double? = null,
        val weatherCode: Int,
        val windKmh: Double? = null,
        val humidityPercent: Int? = null,
        val tempMinC: Double? = null,
        val tempMaxC: Double? = null,
    )

    fun format(snapshot: Snapshot): String {
        val city = snapshot.city.trim().ifBlank { "вашем городе" }
        val temp = formatTemp(snapshot.temperatureC)
        val desc = WeatherCodes.describeRu(snapshot.weatherCode)
        val parts = mutableListOf<String>()
        parts += "Сейчас в городе $city $temp, $desc."
        snapshot.feelsLikeC?.let { feels ->
            if (kotlin.math.abs(feels - snapshot.temperatureC) >= 0.5) {
                parts += "Ощущается как ${formatTemp(feels)}."
            }
        }
        val wind = snapshot.windKmh
        if (wind != null && wind >= 0) {
            parts += "Ветер ${formatOneDecimal(wind)} км/ч."
        }
        snapshot.humidityPercent?.let { h ->
            if (h in 0..100) parts += "Влажность $h%."
        }
        val min = snapshot.tempMinC
        val max = snapshot.tempMaxC
        if (min != null && max != null) {
            parts += "Сегодня от ${formatTemp(min)} до ${formatTemp(max)}."
        }
        return parts.joinToString(" ")
    }

    fun formatTemp(celsius: Double): String {
        val rounded = celsius.roundToInt()
        return if (rounded > 0) "+$rounded°C" else "$rounded°C"
    }

    private fun formatOneDecimal(value: Double): String {
        val scaled = (value * 10.0).roundToInt() / 10.0
        return if (scaled == scaled.toLong().toDouble()) {
            scaled.toLong().toString()
        } else {
            scaled.toString()
        }
    }
}
