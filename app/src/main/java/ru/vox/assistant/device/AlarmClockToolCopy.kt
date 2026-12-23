package ru.vox.assistant.device

import ru.vox.core.agent.AgentLocale

/**
 * Localized tool-result copy for [AlarmClockActions] post-launch verification.
 * Mirrors `alarm_tool_*` string resources (EN default / RU).
 */
object AlarmClockToolCopy {

    const val STATUS_UI_CONFIRMATION_REQUIRED = "UI_CONFIRMATION_REQUIRED"
    const val STATUS_CLOCK_UI_OPEN = "CLOCK_UI_OPEN"
    const val STATUS_NO_CLOCK_UI = "NO_CLOCK_UI"
    const val STATUS_A11Y_UNAVAILABLE = "A11Y_UNAVAILABLE"

    fun formatAlarmResult(
        locale: AgentLocale,
        outcome: AlarmClockUiClassifier.Outcome,
        hour: Int,
        minute: Int,
        packageName: String?,
        screenJson: String?,
        a11yActive: Boolean,
    ): String {
        val time = "%02d:%02d".format(hour, minute)
        if (!a11yActive) {
            return buildResult(
                status = STATUS_A11Y_UNAVAILABLE,
                body = a11yUnavailableAlarm(locale, time),
                screenJson = null,
            )
        }
        val (status, body) = when (outcome) {
            AlarmClockUiClassifier.Outcome.UI_CONFIRMATION_REQUIRED ->
                STATUS_UI_CONFIRMATION_REQUIRED to confirmationRequiredAlarm(locale, time, packageName)
            AlarmClockUiClassifier.Outcome.CLOCK_UI_OPEN ->
                STATUS_CLOCK_UI_OPEN to clockUiOpenAlarm(locale, time, packageName)
            AlarmClockUiClassifier.Outcome.NO_CLOCK_UI ->
                STATUS_NO_CLOCK_UI to noClockUiAlarm(locale, time)
        }
        return buildResult(status, body, screenJson)
    }

    fun formatTimerResult(
        locale: AgentLocale,
        outcome: AlarmClockUiClassifier.Outcome,
        lengthSeconds: Int,
        packageName: String?,
        screenJson: String?,
        a11yActive: Boolean,
    ): String {
        val duration = formatDuration(lengthSeconds, locale)
        if (!a11yActive) {
            return buildResult(
                status = STATUS_A11Y_UNAVAILABLE,
                body = a11yUnavailableTimer(locale, duration),
                screenJson = null,
            )
        }
        val (status, body) = when (outcome) {
            AlarmClockUiClassifier.Outcome.UI_CONFIRMATION_REQUIRED ->
                STATUS_UI_CONFIRMATION_REQUIRED to confirmationRequiredTimer(locale, duration, packageName)
            AlarmClockUiClassifier.Outcome.CLOCK_UI_OPEN ->
                STATUS_CLOCK_UI_OPEN to clockUiOpenTimer(locale, duration, packageName)
            AlarmClockUiClassifier.Outcome.NO_CLOCK_UI ->
                STATUS_NO_CLOCK_UI to noClockUiTimer(locale, duration)
        }
        return buildResult(status, body, screenJson)
    }

    private fun buildResult(status: String, body: String, screenJson: String?): String =
        buildString {
            append("status=").append(status).append('\n')
            append(body)
            if (!screenJson.isNullOrBlank() && screenJson != "[]") {
                append("\n\nscreen_snapshot=\n").append(screenJson)
            }
        }

    private fun confirmationRequiredAlarm(
        locale: AgentLocale,
        time: String,
        packageName: String?,
    ): String = when (locale) {
        AgentLocale.RU ->
            "Открылся экран настройки будильника (pkg=${packageName ?: "?"}) — будильник на $time ещё НЕ сохранён! " +
                "Нажми кнопку подтверждения (галочка ✓ / Сохранить / ОК / Готово), затем вызови read_screen " +
                "и убедись в списке будильников, что будильник на $time появился и включён. " +
                "Только после этого отвечай пользователю. Не говори «будильник поставлен», пока это не подтверждено."
        AgentLocale.EN ->
            "Alarm setup UI opened (pkg=${packageName ?: "?"}) — the $time alarm is NOT saved yet! " +
                "Tap the confirm control (checkmark ✓ / Save / OK / Done), then call read_screen " +
                "and verify $time appears in the alarms list and is enabled. " +
                "Only then tell the user. Never say the alarm is set until that is confirmed."
    }

    private fun clockUiOpenAlarm(
        locale: AgentLocale,
        time: String,
        packageName: String?,
    ): String = when (locale) {
        AgentLocale.RU ->
            "Открылось приложение часов (pkg=${packageName ?: "?"}). " +
                "Проверь на снимке / через read_screen, что будильник на $time есть в списке и включён " +
                "(при необходимости прокрути список). Не говори «поставлен», пока не убедишься."
        AgentLocale.EN ->
            "Clock app is open (pkg=${packageName ?: "?"}). " +
                "Check the snapshot / call read_screen to verify $time is in the alarms list and enabled " +
                "(scroll if needed). Do not say it is set until verified."
    }

    private fun noClockUiAlarm(locale: AgentLocale, time: String): String = when (locale) {
        AgentLocale.RU ->
            "Системный запрос будильника на $time отправлен без открытия UI часов " +
                "(EXTRA_SKIP_UI, похоже, сработал в фоне). Это ещё не проверка списка: " +
                "при сомнении открой часы (open_app) и read_screen. Не утверждай «поставлен» без проверки."
        AgentLocale.EN ->
            "System alarm request for $time was sent without opening clock UI " +
                "(EXTRA_SKIP_UI likely applied in the background). This is not a list verification: " +
                "if unsure, open_app the clock and read_screen. Do not claim it is set without checking."
    }

    private fun a11yUnavailableAlarm(locale: AgentLocale, time: String): String = when (locale) {
        AgentLocale.RU ->
            "Запрос будильника на $time отправлен, но Accessibility неактивен — " +
                "нельзя проверить, открылся ли экран подтверждения. Не утверждай «поставлен»."
        AgentLocale.EN ->
            "Alarm request for $time was sent, but Accessibility is inactive — " +
                "cannot verify whether a confirmation UI opened. Do not claim it is set."
    }

    private fun confirmationRequiredTimer(
        locale: AgentLocale,
        duration: String,
        packageName: String?,
    ): String = when (locale) {
        AgentLocale.RU ->
            "Открылся экран настройки таймера (pkg=${packageName ?: "?"}) — таймер на $duration ещё НЕ запущен! " +
                "Нажми подтверждение (✓ / Старт / Сохранить / ОК / Готово), затем read_screen " +
                "и убедись, что таймер запущен. Только после этого отвечай пользователю."
        AgentLocale.EN ->
            "Timer setup UI opened (pkg=${packageName ?: "?"}) — the $duration timer is NOT started yet! " +
                "Tap confirm (✓ / Start / Save / OK / Done), then read_screen " +
                "and verify the timer is running. Only then tell the user."
    }

    private fun clockUiOpenTimer(
        locale: AgentLocale,
        duration: String,
        packageName: String?,
    ): String = when (locale) {
        AgentLocale.RU ->
            "Открылось приложение часов (pkg=${packageName ?: "?"}). " +
                "Проверь на снимке / через read_screen, что таймер на $duration запущен. " +
                "Не говори «поставлен», пока не убедишься."
        AgentLocale.EN ->
            "Clock app is open (pkg=${packageName ?: "?"}). " +
                "Check the snapshot / call read_screen to verify the $duration timer is running. " +
                "Do not say it is set until verified."
    }

    private fun noClockUiTimer(locale: AgentLocale, duration: String): String = when (locale) {
        AgentLocale.RU ->
            "Системный запрос таймера на $duration отправлен без открытия UI часов. " +
                "При сомнении открой часы и read_screen. Не утверждай «поставлен» без проверки."
        AgentLocale.EN ->
            "System timer request for $duration was sent without opening clock UI. " +
                "If unsure, open the clock and read_screen. Do not claim it is set without checking."
    }

    private fun a11yUnavailableTimer(locale: AgentLocale, duration: String): String = when (locale) {
        AgentLocale.RU ->
            "Запрос таймера на $duration отправлен, но Accessibility неактивен — " +
                "нельзя проверить UI. Не утверждай «поставлен»."
        AgentLocale.EN ->
            "Timer request for $duration was sent, but Accessibility is inactive — " +
                "cannot verify UI. Do not claim it is set."
    }

    private fun formatDuration(totalSeconds: Int, locale: AgentLocale): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return when (locale) {
            AgentLocale.RU -> buildString {
                if (h > 0) append("${h}ч ")
                if (m > 0 || h > 0) append("${m}м ")
                if (s > 0 || (h == 0 && m == 0)) append("${s}с")
            }.trim()
            AgentLocale.EN -> buildString {
                if (h > 0) append("${h}h ")
                if (m > 0 || h > 0) append("${m}m ")
                if (s > 0 || (h == 0 && m == 0)) append("${s}s")
            }.trim()
        }
    }
}
