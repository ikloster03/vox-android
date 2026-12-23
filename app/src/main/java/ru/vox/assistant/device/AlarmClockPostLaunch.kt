package ru.vox.assistant.device

import kotlinx.coroutines.delay
import ru.vox.core.agent.AgentLocale
import ru.vox.core.agent.ToolResult
import ru.vox.core.debug.VoxDebugLog

/**
 * After launching SET_ALARM / SET_TIMER, waits for clock UI (when a11y is on)
 * and returns an honest structured [ToolResult] for the agent.
 */
object AlarmClockPostLaunch {
    private const val TAG = "AlarmClock"

    const val DEFAULT_WAIT_MS = 2_000L
    const val DEFAULT_POLL_MS = 200L

    data class ScreenRead(
        val packageName: String?,
        val json: String,
    )

    suspend fun setAlarmVerified(
        hour: Int,
        minute: Int,
        locale: AgentLocale,
        a11yActive: Boolean,
        preferredClockPackage: String? = null,
        knownClockPackages: Set<String> = AlarmClockUiClassifier.knownClockPackages,
        readScreen: suspend () -> ScreenRead,
        waitMs: Long = DEFAULT_WAIT_MS,
        pollMs: Long = DEFAULT_POLL_MS,
        launch: () -> AlarmClockActions.Result,
    ): ToolResult {
        val launched = launch()
        if (!launched.ok) return ToolResult.Err(launched.message)
        return verify(
            kind = AlarmClockUiClassifier.Kind.ALARM,
            a11yActive = a11yActive,
            preferredClockPackage = preferredClockPackage,
            knownClockPackages = knownClockPackages,
            readScreen = readScreen,
            waitMs = waitMs,
            pollMs = pollMs,
            format = { outcome, pkg, json, active ->
                AlarmClockToolCopy.formatAlarmResult(
                    locale = locale,
                    outcome = outcome,
                    hour = hour,
                    minute = minute,
                    packageName = pkg,
                    screenJson = json,
                    a11yActive = active,
                )
            },
        )
    }

    suspend fun setTimerVerified(
        lengthSeconds: Int,
        locale: AgentLocale,
        a11yActive: Boolean,
        preferredClockPackage: String? = null,
        knownClockPackages: Set<String> = AlarmClockUiClassifier.knownClockPackages,
        readScreen: suspend () -> ScreenRead,
        waitMs: Long = DEFAULT_WAIT_MS,
        pollMs: Long = DEFAULT_POLL_MS,
        launch: () -> AlarmClockActions.Result,
    ): ToolResult {
        val launched = launch()
        if (!launched.ok) return ToolResult.Err(launched.message)
        return verify(
            kind = AlarmClockUiClassifier.Kind.TIMER,
            a11yActive = a11yActive,
            preferredClockPackage = preferredClockPackage,
            knownClockPackages = knownClockPackages,
            readScreen = readScreen,
            waitMs = waitMs,
            pollMs = pollMs,
            format = { outcome, pkg, json, active ->
                AlarmClockToolCopy.formatTimerResult(
                    locale = locale,
                    outcome = outcome,
                    lengthSeconds = lengthSeconds,
                    packageName = pkg,
                    screenJson = json,
                    a11yActive = active,
                )
            },
        )
    }

    private suspend fun verify(
        kind: AlarmClockUiClassifier.Kind,
        a11yActive: Boolean,
        preferredClockPackage: String?,
        knownClockPackages: Set<String>,
        readScreen: suspend () -> ScreenRead,
        waitMs: Long,
        pollMs: Long,
        format: (
            AlarmClockUiClassifier.Outcome,
            String?,
            String?,
            Boolean,
        ) -> String,
    ): ToolResult {
        if (!a11yActive) {
            val text = format(
                AlarmClockUiClassifier.Outcome.NO_CLOCK_UI,
                null,
                null,
                false,
            )
            VoxDebugLog.i(TAG, "post-launch a11y inactive")
            return ToolResult.Ok(text)
        }

        val clocks = knownClockPackages.toMutableSet()
        preferredClockPackage?.takeIf { it.isNotBlank() }?.let { clocks += it }

        val snapshot = awaitClockOrTimeout(
            readScreen = readScreen,
            knownClockPackages = clocks,
            waitMs = waitMs,
            pollMs = pollMs,
        )
        val classification = AlarmClockUiClassifier.classify(
            kind = kind,
            packageName = snapshot.packageName,
            screenJson = snapshot.json,
            knownClockPackages = clocks,
        )
        VoxDebugLog.i(
            TAG,
            "post-launch outcome=${classification.outcome} pkg=${classification.packageName} " +
                "markers=${classification.matchedMarkers}",
        )
        val text = format(
            classification.outcome,
            classification.packageName,
            snapshot.json,
            true,
        )
        return ToolResult.Ok(text)
    }

    suspend fun awaitClockOrTimeout(
        readScreen: suspend () -> ScreenRead,
        knownClockPackages: Set<String>,
        waitMs: Long = DEFAULT_WAIT_MS,
        pollMs: Long = DEFAULT_POLL_MS,
    ): ScreenRead {
        val deadline = System.currentTimeMillis() + waitMs
        var last = readScreen()
        val clockKeys = knownClockPackages.map { it.lowercase() }.toSet()
        while (System.currentTimeMillis() < deadline) {
            val pkg = last.packageName
            val isClock = AlarmClockUiClassifier.isLikelyClockPackage(pkg) ||
                (pkg != null && pkg.lowercase() in clockKeys)
            val hasConfirmHint = last.json.contains("Новый будильник", ignoreCase = true) ||
                last.json.contains("New alarm", ignoreCase = true) ||
                last.json.contains("✓") ||
                last.json.contains("Save", ignoreCase = true) ||
                last.json.contains("Сохранить", ignoreCase = true)
            if ((isClock && !ScreenSnapshotWaiter.isEmptySnapshot(last.json)) || hasConfirmHint) {
                // Brief settle so HyperOS finishes publishing nodes after package switch.
                delay(pollMs)
                last = readScreen()
                return last
            }
            delay(pollMs)
            last = readScreen()
        }
        return last
    }
}
