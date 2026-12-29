package ru.vox.assistant.data.scenarios

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import ru.vox.assistant.device.AppLauncher
import ru.vox.assistant.ui.assistant.AgentSessionController
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.VoxAccessibilityService

/**
 * Runs one scenario prompt through the normal agent session after opening the target app.
 */
class ScenarioAgentExecutor(
    private val openApp: (String) -> AppLauncher.LaunchResult,
    private val agentSession: () -> AgentSessionController?,
    private val awaitForegroundMs: Long = 8_000L,
    private val awaitTurnMs: Long = 120_000L,
    private val pollMs: Long = 250L,
    private val foregroundPackage: () -> String? = {
        VoxAccessibilityService.instance?.lastSnapshotPackage()
    },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    suspend fun execute(
        item: ScenarioQueueBuilder.QueueItem,
        ctx: ScenarioBatchSession.RunContext,
    ): ScenarioResult {
        val started = clockMs()
        val def = item.scenario.definition
        if (ctx.isStopRequested()) {
            return ScenarioResult(
                scenarioId = def.id,
                categoryId = item.categoryId,
                packageName = item.packageName,
                appLabel = item.appLabel,
                status = ScenarioRunStatus.SKIPPED,
                durationMs = 0L,
                error = "cancelled_before_start",
            )
        }

        val launch = openApp(item.packageName)
        if (!launch.ok) {
            return ScenarioResult(
                scenarioId = def.id,
                categoryId = item.categoryId,
                packageName = item.packageName,
                appLabel = item.appLabel,
                status = ScenarioRunStatus.FAILED,
                durationMs = clockMs() - started,
                error = "launch_failed:${launch.message}",
            )
        }

        awaitTarget(item.packageName)
        if (ctx.isStopRequested()) {
            return ScenarioResult(
                scenarioId = def.id,
                categoryId = item.categoryId,
                packageName = item.packageName,
                appLabel = item.appLabel,
                status = ScenarioRunStatus.SKIPPED,
                durationMs = clockMs() - started,
                error = "cancelled_after_launch",
            )
        }

        val session = agentSession()
            ?: return ScenarioResult(
                scenarioId = def.id,
                categoryId = item.categoryId,
                packageName = item.packageName,
                appLabel = item.appLabel,
                status = ScenarioRunStatus.FAILED,
                durationMs = clockMs() - started,
                error = "no_agent_session",
            )

        val prompt = buildPrompt(def, item, ctx.localeIsRu)
        val beforeSeq = session.state.value.completedSeq
        session.submit(prompt)

        val outcome = awaitTurn(session, beforeSeq, ctx)
        val status = ScenarioResultClassifier.classify(def, outcome)
        if (status == ScenarioRunStatus.PASSED) {
            ScenarioDeleteSafety.trackCreated(ctx.trackedArtifacts, def.createsArtifactLabel)
        }
        return ScenarioResult(
            scenarioId = def.id,
            categoryId = item.categoryId,
            packageName = item.packageName,
            appLabel = item.appLabel,
            status = status,
            durationMs = clockMs() - started,
            verifierDetail = outcome.assistantText?.take(200),
            error = outcome.error,
        )
    }

    private fun buildPrompt(
        def: ScenarioDefinition,
        item: ScenarioQueueBuilder.QueueItem,
        localeIsRu: Boolean,
    ): String {
        val body = def.promptFor(localeIsRu)
        val target = if (localeIsRu) {
            "Целевое приложение: ${item.appLabel} (пакет ${item.packageName})."
        } else {
            "Target app: ${item.appLabel} (package ${item.packageName})."
        }
        val safety = if (localeIsRu) {
            "Не читай все узлы экрана вслух. Микрофон не используй."
        } else {
            "Do not read every screen node aloud. Do not use the microphone."
        }
        return "$target\n$safety\n\n$body"
    }

    private suspend fun awaitTarget(packageName: String) {
        val deadline = clockMs() + awaitForegroundMs
        while (clockMs() < deadline) {
            val fg = foregroundPackage()
            if (fg != null && fg.equals(packageName, ignoreCase = true)) return
            delay(pollMs)
        }
        VoxDebugLog.w(TAG, "foreground wait expired pkg=$packageName last=${foregroundPackage()}")
    }

    private suspend fun awaitTurn(
        session: AgentSessionController,
        beforeSeq: Long,
        ctx: ScenarioBatchSession.RunContext,
    ): ScenarioResultClassifier.TurnOutcome {
        val done = withTimeoutOrNull(awaitTurnMs) {
            while (true) {
                if (ctx.isStopRequested()) {
                    session.stopByUserOverlayButton()
                    return@withTimeoutOrNull ScenarioResultClassifier.TurnOutcome(cancelled = true)
                }
                val st = session.state.value
                if (st.awaitingConfirmation) {
                    // Deletes / sensitive tools: do not auto-confirm; abandon as skipped.
                    VoxDebugLog.i(TAG, "awaiting confirmation — abandon scenario auto-confirm")
                    session.cancelActive()
                    return@withTimeoutOrNull ScenarioResultClassifier.TurnOutcome(
                        awaitingConfirmationAbandoned = true,
                        assistantText = st.confirmationSummary,
                    )
                }
                if (!st.busy && st.completedSeq > beforeSeq) {
                    return@withTimeoutOrNull ScenarioResultClassifier.TurnOutcome(
                        assistantText = st.responseText,
                        error = null,
                    )
                }
                delay(pollMs)
            }
            @Suppress("UNREACHABLE_CODE")
            ScenarioResultClassifier.TurnOutcome(error = "unreachable")
        }
        return done ?: ScenarioResultClassifier.TurnOutcome(error = "turn_timeout")
    }

    companion object {
        private const val TAG = "ScenarioAgent"
    }
}
