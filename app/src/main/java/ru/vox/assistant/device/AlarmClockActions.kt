package ru.vox.assistant.device

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import ru.vox.core.debug.VoxDebugLog

/**
 * Launches system clock intents for [AlarmClock.ACTION_SET_ALARM] /
 * [AlarmClock.ACTION_SET_TIMER]. Requires `com.android.alarm.permission.SET_ALARM`.
 */
object AlarmClockActions {
    private const val TAG = "AlarmClock"

    data class Result(
        val ok: Boolean,
        val message: String,
    )

    fun validateAlarm(hour: Int, minute: Int): String? = when {
        hour !in 0..23 -> "Некорректный час: $hour (ожидается 0–23)"
        minute !in 0..59 -> "Некорректная минута: $minute (ожидается 0–59)"
        else -> null
    }

    fun validateTimer(lengthSeconds: Int): String? = when {
        lengthSeconds <= 0 -> "Длительность таймера должна быть больше 0 секунд"
        lengthSeconds > 24 * 60 * 60 -> "Длительность таймера слишком большая"
        else -> null
    }

    fun setAlarm(
        context: Context,
        hour: Int,
        minute: Int,
        message: String? = null,
        /**
         * Prefer silent system save when the OEM honors it. HyperOS often ignores this
         * and still opens a confirmation UI — callers MUST verify via [AlarmClockPostLaunch].
         */
        skipUi: Boolean = true,
    ): Result {
        validateAlarm(hour, minute)?.let { return Result(false, it) }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_SKIP_UI, skipUi)
            val label = message?.trim().orEmpty()
            if (label.isNotEmpty()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
            }
        }
        return launch(context, intent) {
            val time = "%02d:%02d".format(hour, minute)
            val label = message?.trim()?.takeIf { it.isNotEmpty() }
            if (label != null) {
                "Будильник на $time («$label») запрошен"
            } else {
                "Будильник на $time запрошен"
            }
        }
    }

    /** Opens the system Clock alarm list for on-screen verification. */
    fun showAlarms(context: Context, clockPackage: String? = null): Result {
        val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            clockPackage?.takeIf { it.isNotBlank() }?.let { setPackage(it) }
        }
        if (intent.`package` != null && intent.resolveActivity(context.packageManager) == null) {
            intent.setPackage(null)
        }
        return launch(context, intent) { "Открыт список будильников" }
    }

    fun setTimer(
        context: Context,
        lengthSeconds: Int,
        message: String? = null,
        /** See [setAlarm] — same SKIP_UI caveat on HyperOS / MIUI. */
        skipUi: Boolean = true,
    ): Result {
        validateTimer(lengthSeconds)?.let { return Result(false, it) }
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(AlarmClock.EXTRA_LENGTH, lengthSeconds)
            putExtra(AlarmClock.EXTRA_SKIP_UI, skipUi)
            val label = message?.trim().orEmpty()
            if (label.isNotEmpty()) {
                putExtra(AlarmClock.EXTRA_MESSAGE, label)
            }
        }
        return launch(context, intent) {
            val label = message?.trim()?.takeIf { it.isNotEmpty() }
            val duration = formatDuration(lengthSeconds)
            if (label != null) {
                "Таймер на $duration («$label») запрошен"
            } else {
                "Таймер на $duration запрошен"
            }
        }
    }

    private fun launch(
        context: Context,
        intent: Intent,
        successMessage: () -> String,
    ): Result {
        return try {
            if (intent.resolveActivity(context.packageManager) == null) {
                VoxDebugLog.w(TAG, "no activity for ${intent.action}")
                return Result(false, "На устройстве нет приложения часов для этого действия")
            }
            ru.vox.feature.a11y.VoxActionMarker.markVoxAction(durationMs = 1200L)
            context.startActivity(intent)
            val msg = successMessage()
            VoxDebugLog.i(TAG, msg)
            Result(true, msg)
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "launch failed: ${t.message}")
            Result(false, "Не удалось открыть часы: ${t.message ?: "ошибка"}")
        }
    }

    private fun formatDuration(totalSeconds: Int): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return buildString {
            if (h > 0) append("${h}ч ")
            if (m > 0 || h > 0) append("${m}м ")
            if (s > 0 || (h == 0 && m == 0)) append("${s}с")
        }.trim()
    }
}
