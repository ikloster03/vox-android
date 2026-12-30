package ru.vox.assistant.ui.assistant

import java.time.Instant
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import ru.vox.core.agent.BuiltinTools
import ru.vox.core.agent.ToolResult
import ru.vox.core.agent.TurnFailureLedger
import ru.vox.feature.a11y.TelegramSendClickPolicy

/**
 * Production decision after a gated Telegram Send `ui_action` click.
 * Tests call this directly instead of copying guard/ledger side effects.
 */
object TelegramUiSendDecision {

    sealed class Outcome {
        data class Achieved(val result: ToolResult.GoalAchieved) : Outcome()
        data class Unconfirmed(val result: ToolResult.Err) : Outcome()
        data object NotApplicable : Outcome()
    }

    /**
     * @param verifyConfirmed returns true when post-click screen evidence confirms send.
     */
    fun afterGuardedSendClick(
        sendClickSucceeded: Boolean,
        chat: String?,
        text: String?,
        beforeMessageCount: Int,
        sendStartedAt: Instant?,
        planTaskId: String? = null,
        verifyConfirmed: (messageText: String, beforeCount: Int, started: Instant) -> Boolean,
    ): Outcome {
        if (!sendClickSucceeded) return Outcome.NotApplicable
        val c = chat?.takeIf { it.isNotBlank() } ?: return Outcome.NotApplicable
        val t = text?.takeIf { it.isNotBlank() } ?: return Outcome.NotApplicable
        val started = sendStartedAt ?: Instant.now()
        return if (verifyConfirmed(t, beforeMessageCount, started)) {
            TelegramResumeSendGuard.noteVerified(c, t, planTaskId)
            Outcome.Achieved(
                ToolResult.GoalAchieved(
                    identityTool = BuiltinTools.SEND_TELEGRAM_MESSAGE,
                    identityArgsJson = TurnFailureLedger.telegramIdentityArgsJson(c),
                    summary = "Сообщение отправлено ($c): подтверждено на экране после Отправить.",
                ),
            )
        } else {
            TelegramResumeSendGuard.noteUnconfirmed(
                chat = c,
                text = t,
                planTaskId = planTaskId,
                beforeMessageCount = beforeMessageCount,
                sendStartedAt = started,
            )
            Outcome.Unconfirmed(
                ToolResult.Err(
                    "Отправка не подтверждена в ленте чата после Отправить. " +
                        TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY,
                ),
            )
        }
    }

    /** Whether a ui_action args payload targets a Send that should consult the guard. */
    fun shouldConsultGuardForSendClick(pendingChat: String?, pendingText: String?): Boolean =
        !pendingChat.isNullOrBlank() && !pendingText.isNullOrBlank()

    fun blockUiSendIfNeeded(
        pendingChat: String?,
        pendingText: String?,
        planTaskId: String? = null,
    ): String? {
        if (!shouldConsultGuardForSendClick(pendingChat, pendingText)) return null
        return TelegramResumeSendGuard.blockReason(pendingChat!!, pendingText!!, planTaskId)
    }

    fun chatFromIdentityArgs(identityArgsJson: String): String? {
        val el = runCatching {
            kotlinx.serialization.json.Json.parseToJsonElement(identityArgsJson)
        }.getOrNull() as? JsonObject ?: return null
        return el["chat"]?.jsonPrimitive?.contentOrNull
    }
}
