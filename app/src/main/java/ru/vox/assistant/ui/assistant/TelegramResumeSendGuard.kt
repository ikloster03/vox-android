package ru.vox.assistant.ui.assistant

import java.time.Instant
import java.time.ZoneId
import ru.vox.assistant.data.UnconfirmedTelegramSend
import ru.vox.core.agent.BuiltinTools
import ru.vox.core.agent.ToolResult
import ru.vox.core.agent.TurnFailureLedger
import ru.vox.feature.a11y.ScreenDistiller
import ru.vox.feature.a11y.TelegramChatContext
import ru.vox.feature.a11y.TelegramRecipientGate
import ru.vox.feature.a11y.TelegramSendClickPolicy
import ru.vox.feature.a11y.TelegramSendPlanner

/**
 * Blocks a second Telegram send (adapter or guarded `ui_action` Send) for the
 * same chat+text after an unconfirmed outcome until the **target** chat is open
 * per the #84 recipient check with the text absent, or the user explicitly asks
 * to send again.
 *
 * Pending entries are keyed by Plan task id + chat + text so completing or
 * deleting one Plan row does not drop another's guard. Persistable snapshot
 * includes before-count and send start time for AlreadySent correlation; never
 * log message text.
 */
object TelegramResumeSendGuard {

    data class Pending(
        val planTaskId: String,
        val chatNorm: String,
        val textNorm: String,
        val beforeMessageCount: Int = 0,
        val sendStartedAtEpochMs: Long = 0L,
        val chatChecked: Boolean = false,
        val explicitResend: Boolean = false,
    ) {
        fun key(): String = keyOf(planTaskId, chatNorm, textNorm)

        /** Redacted — never print message text in logs / diagnostics. */
        override fun toString(): String =
            "Pending(plan=$planTaskId, chat=$chatNorm, textLen=${textNorm.length}, " +
                "before=$beforeMessageCount, started=$sendStartedAtEpochMs, " +
                "checked=$chatChecked, explicit=$explicitResend)"
    }

    sealed class ScreenCheckResult {
        data class AlreadySent(val chat: String, val text: String) : ScreenCheckResult()
        data class TargetChatOpen(val chat: String, val text: String) : ScreenCheckResult()
        data class AskUser(val question: String) : ScreenCheckResult()
        data object NoMatch : ScreenCheckResult()
    }

    private val pending = linkedMapOf<String, Pending>()

    /** Keys verified in this process; a stale disk copy must not restore them. */
    private val verifiedKeys = mutableSetOf<String>()

    @Synchronized
    fun reset() {
        pending.clear()
        verifiedKeys.clear()
    }

    @Synchronized
    fun clearForPlan(planTaskId: String) {
        if (planTaskId.isBlank()) return
        pending.keys.filter { pending[it]?.planTaskId == planTaskId }.forEach { pending.remove(it) }
    }

    @Synchronized
    fun noteUnconfirmed(
        chat: String,
        text: String,
        planTaskId: String? = null,
        beforeMessageCount: Int = 0,
        sendStartedAt: Instant? = null,
    ) {
        val c = norm(chat)
        val t = norm(text)
        if (c.isEmpty() || t.isEmpty()) return
        val plan = planTaskId?.trim().orEmpty()
        val k = keyOf(plan, c, t)
        pending[k] = Pending(
            planTaskId = plan,
            chatNorm = c,
            textNorm = t,
            beforeMessageCount = beforeMessageCount.coerceAtLeast(0),
            sendStartedAtEpochMs = sendStartedAt?.toEpochMilli() ?: 0L,
        )
    }

    @Synchronized
    fun noteVerified(chat: String, text: String, planTaskId: String? = null) {
        val c = norm(chat)
        val t = norm(text)
        if (planTaskId != null) {
            val key = keyOf(planTaskId.trim(), c, t)
            pending.remove(key)
            verifiedKeys.add(key)
            return
        }
        pending.keys.filter {
            val p = pending[it] ?: return@filter false
            p.chatNorm == c && p.textNorm == t
        }.forEach {
            pending.remove(it)
            verifiedKeys.add(it)
        }
    }

    /** Only an unambiguous reply for one pending send may authorize a retry. */
    @Synchronized
    fun noteUserText(userText: String?, planTaskId: String = "") {
        val command = norm(userText.orEmpty()).trimEnd('.', '!')
        if (command !in setOf(
                "отправь ещё раз", "отправь еще раз", "отправь повторно",
                "повтори отправку", "send again", "resend",
            )
        ) return
        val entry = pending.values.singleOrNull { it.planTaskId == planTaskId } ?: return
        pending[entry.key()] = entry.copy(explicitResend = true)
    }

    /**
     * Evaluate a Telegram screen read against pending entries.
     *
     * [AlreadySent] only when the message count grew since the pending send or
     * [TelegramSendClickPolicy.correlateSendTimestamp] ties an outgoing bubble to
     * this send. Visible text that cannot be tied is unknown — [AskUser] when
     * [allowAskUser] (resume of that send), otherwise [NoMatch] without unlocking.
     * [TargetChatOpen] only when the target chat is open and the text is absent.
     *
     * Ambiguous / bubble-only screens ask only when [allowAskUser]; otherwise the
     * normal screen is returned so unrelated navigation is not interrupted.
     */
    @Synchronized
    fun evaluateScreenCheck(
        nodes: List<ScreenDistiller.DistilledNode>,
        packageName: String?,
        allowAskUser: Boolean = false,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
        planTaskId: String? = null,
    ): ScreenCheckResult {
        if (pending.isEmpty()) return ScreenCheckResult.NoMatch
        if (!TelegramRecipientGate.isTelegramPackage(packageName) &&
            nodes.none { TelegramRecipientGate.isTelegramPackage(it.packageName) }
        ) {
            return ScreenCheckResult.NoMatch
        }
        var ask: String? = null
        for (p in pending.values.toList()) {
            if (planTaskId != null && p.planTaskId != planTaskId) continue
            val queries = TelegramSendPlanner.chatSearchQueries(p.chatNorm)
            val evidence = TelegramChatContext.evaluateRecipient(nodes, queries)
            when (evidence.status) {
                TelegramChatContext.RecipientStatus.AMBIGUOUS,
                TelegramChatContext.RecipientStatus.BUBBLE_ONLY,
                -> {
                    if (allowAskUser) {
                        ask = "Не уверен, тот ли это чат «${p.chatNorm}». " +
                            "Уточни: сообщение уже ушло, или отправить ещё раз?"
                    }
                    continue
                }
                else -> Unit
            }
            if (!evidence.allowsTypeOrSend) continue

            val labels = nodes.flatMap { listOf(it.text, it.desc) }
            val editableFlags = nodes.flatMap { listOf(it.editable, it.editable) }
            val afterCount = TelegramSendClickPolicy.countMessageInChat(
                nodeLabels = labels,
                messageText = p.textNorm,
                editableFlags = editableFlags,
            )
            val startedMs = p.sendStartedAtEpochMs
            val correlation = if (startedMs > 0L) {
                TelegramSendClickPolicy.correlateSendTimestamp(
                    nodeLabels = labels,
                    messageText = p.textNorm,
                    taskStartedAt = Instant.ofEpochMilli(startedMs),
                    editableFlags = editableFlags,
                    now = now,
                    zone = zone,
                )
            } else {
                null
            }
            val countUp = afterCount > p.beforeMessageCount
            val timeTied = correlation?.matchesTaskWindow == true && afterCount > 0
            val stale = correlation?.latestParsed != null && !timeTied
            if (!stale && (countUp || timeTied)) {
                noteVerified(p.chatNorm, p.textNorm, p.planTaskId)
                return ScreenCheckResult.AlreadySent(p.chatNorm, p.textNorm)
            }
            if (afterCount > 0) {
                // Visible but not tied to this send — neither complete nor unlock.
                if (allowAskUser) {
                    ask = "В чате «${p.chatNorm}» вижу похожий текст, но не уверен, " +
                        "что это наше сообщение. Уже ушло, или отправить ещё раз?"
                }
                continue
            }
            pending[p.key()] = p.copy(chatChecked = true)
            return ScreenCheckResult.TargetChatOpen(p.chatNorm, p.textNorm)
        }
        if (allowAskUser && ask != null) return ScreenCheckResult.AskUser(ask)
        return ScreenCheckResult.NoMatch
    }

    /**
     * @return block message when send must not run, or null when allowed.
     */
    @Synchronized
    fun blockReason(chat: String, text: String, planTaskId: String? = null): String? {
        val c = norm(chat)
        val t = norm(text)
        val matches = pending.values.filter { it.chatNorm == c && it.textNorm == t }
        if (matches.isEmpty()) return null
        val current = if (planTaskId == null) matches.singleOrNull() else matches.find { it.planTaskId == planTaskId }
        if (current?.chatChecked == true || current?.explicitResend == true) return null
        return "Сначала проверь чат через read_screen — повторная отправка заблокирована. " +
            TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY
    }

    /** ReAct may queue a Send directly after read_screen in the same batch. */
    class TurnReceipts {
        private val verified = mutableSetOf<String>()

        fun remember(planId: String?, chat: String, text: String) {
            verified += keyOf(planId.orEmpty(), norm(chat), norm(text))
        }

        fun contains(planId: String?, chat: String, text: String): Boolean =
            keyOf(planId.orEmpty(), norm(chat), norm(text)) in verified
    }

    /** Check the same normalized recipient and body that the adapter will use. */
    suspend fun dispatch(
        chat: String,
        text: String,
        planTaskId: String?,
        receipts: TurnReceipts? = null,
        send: suspend () -> ToolResult,
    ): ToolResult {
        val args = TelegramSendPlanner.normalizeChatAndText(chat, text)
        if (receipts?.contains(planTaskId, args.chat, args.text) == true) {
            return ToolResult.GoalAchieved(
                identityTool = BuiltinTools.SEND_TELEGRAM_MESSAGE,
                identityArgsJson = TurnFailureLedger.telegramIdentityArgsJson(args.chat),
                summary = "Отправка уже подтверждена. Повторно не отправляю.",
            )
        }
        blockReason(args.chat, args.text, planTaskId.orEmpty())?.let { return ToolResult.Err(it) }
        return send()
    }

    @Synchronized
    fun hasPending(): Boolean = pending.isNotEmpty()

    @Synchronized
    fun pendingCount(): Int = pending.size

    /** Persistable copy for one Plan row — callers must not log [UnconfirmedTelegramSend.textNorm]. */
    @Synchronized
    fun snapshotForPlan(planTaskId: String): List<UnconfirmedTelegramSend> {
        val id = planTaskId.trim()
        if (id.isEmpty()) return emptyList()
        return pending.values
            .filter { it.planTaskId == id }
            .map {
                UnconfirmedTelegramSend(
                    chatNorm = it.chatNorm,
                    textNorm = it.textNorm,
                    beforeMessageCount = it.beforeMessageCount,
                    sendStartedAtEpochMs = it.sendStartedAtEpochMs,
                )
            }
    }

    /**
     * Replace pending entries for [planTaskId] only — other Plan rows stay intact.
     * Prefer [mergeWithPlan] on resume so a newer in-memory entry is kept.
     */
    @Synchronized
    fun restoreFromPlan(planTaskId: String, entries: List<UnconfirmedTelegramSend>) {
        mergeWithPlan(planTaskId, entries, keepMemory = false)
    }

    /**
     * Merge disk entries with the in-memory guard for [planTaskId].
     * Memory wins on the same chat+text. Disk entries already verified in this
     * process are not restored. Returns the merged persistable list.
     */
    @Synchronized
    fun mergeWithPlan(
        planTaskId: String,
        diskEntries: List<UnconfirmedTelegramSend>,
        keepMemory: Boolean = true,
    ): List<UnconfirmedTelegramSend> {
        val id = planTaskId.trim()
        if (id.isEmpty()) return emptyList()
        val merged = linkedMapOf<String, Pending>()
        diskEntries.forEach { e ->
            val chat = norm(e.chatNorm)
            val text = norm(e.textNorm)
            if (chat.isBlank() || text.isBlank()) return@forEach
            val key = keyOf(id, chat, text)
            if (key in verifiedKeys) return@forEach
            merged[key] = Pending(
                planTaskId = id,
                chatNorm = chat,
                textNorm = text,
                beforeMessageCount = e.beforeMessageCount,
                sendStartedAtEpochMs = e.sendStartedAtEpochMs,
            )
        }
        if (keepMemory) {
            pending.values.filter { it.planTaskId == id }.forEach { live ->
                merged[live.key()] = live
            }
        }
        clearForPlan(id)
        merged.values.forEach { pending[it.key()] = it }
        return merged.values.map {
            UnconfirmedTelegramSend(
                chatNorm = it.chatNorm,
                textNorm = it.textNorm,
                beforeMessageCount = it.beforeMessageCount,
                sendStartedAtEpochMs = it.sendStartedAtEpochMs,
            )
        }
    }

    @Synchronized
    fun forgetVerifiedForPlan(planTaskId: String) {
        val prefix = planTaskId.trim() + "\u0000"
        verifiedKeys.removeAll { it.startsWith(prefix) }
    }

    fun clearMatching(chat: String, text: String) = noteVerified(chat, text)

    private fun norm(raw: String): String =
        raw.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun keyOf(planTaskId: String, chatNorm: String, textNorm: String): String =
        "$planTaskId\u0000$chatNorm\u0000$textNorm"
}
