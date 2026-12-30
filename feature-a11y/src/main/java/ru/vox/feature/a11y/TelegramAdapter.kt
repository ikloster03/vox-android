package ru.vox.feature.a11y

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.delay
import ru.vox.core.data.goal.GoalTimestampVerifier
import ru.vox.core.debug.VoxDebugLog
import java.time.Instant
import java.time.ZoneId

/**
 * High-level Telegram automation using semantic a11y actions
 * (open → locate chat by name → ACTION_SET_TEXT message → click Send).
 *
 * Search always receives the chat name from [TelegramSendPlanner.searchQuery],
 * never the message body. Never reports fake "Сообщение отправлено".
 *
 * Uses [TelegramChatContext] fast-path and [AppNavigationRecovery] when the
 * current window is unexpected (modal / nested / foreign chat).
 */
class TelegramAdapter(
    private val context: Context,
    private val serviceProvider: () -> VoxAccessibilityService? = { VoxAccessibilityService.instance },
) {
    data class Result(val ok: Boolean, val message: String)

    suspend fun openTelegram(): Result = openTelegramInternal(cleanRelaunch = false)

    private suspend fun openTelegramInternal(cleanRelaunch: Boolean): Result {
        for (pkg in TELEGRAM_PACKAGES) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: continue
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (cleanRelaunch) {
                launch.addFlags(
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED,
                )
            }
            return try {
                context.startActivity(launch)
                delay(if (cleanRelaunch) AppNavigationRecovery.RELAUNCH_SETTLE_MS else OPEN_SETTLE_MS)
                Result(true, if (cleanRelaunch) MSG_RELAUNCHED else MSG_OPENED)
            } catch (t: Throwable) {
                Result(false, "Не удалось открыть Telegram ($pkg): ${t.message}")
            }
        }
        val deep = Intent(Intent.ACTION_VIEW, Uri.parse("tg://")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(deep)
            Result(true, "Открыт Telegram через deep link — продолжаю через экран")
        } catch (t: Throwable) {
            Result(false, "Telegram не установлен: ${t.message}")
        }
    }

    suspend fun sendMessage(chatQuery: String, text: String): Result {
        val normalized = TelegramSendPlanner.normalizeChatAndText(chatQuery, text)
        val chat = normalized.chat
        val body = normalized.text
        if (chat.isBlank()) {
            return Result(false, "Нужно имя чата (chat), а не только текст сообщения.")
        }
        if (body.isBlank()) {
            return Result(false, "Нужен текст сообщения (text).")
        }

        val recoveryLog = mutableListOf<String>()
        val first = sendMessageAttempt(chat, body, normalized.swapped, cleanRelaunch = false)
        if (first.ok) return first

        // After a Send click that cleared the composer, do NOT auto-retry compose
        // (would duplicate the message — Vox 0.23.0 triple-send). Ask the model
        // to inspect via read_screen instead.
        if (first.message.contains(TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY)) {
            VoxDebugLog.w(
                TAG,
                "skip recovery resend — composer cleared / unconfirmed; avoid duplicate",
            )
            return first
        }
        // Ambiguous / switched recipient: never recover into another chat.
        if (isRecipientGateFailure(first.message)) {
            VoxDebugLog.w(TAG, "skip recovery resend — recipient gate failure")
            return first
        }

        val service = serviceProvider()
        if (service == null) {
            // Without a11y we cannot recover — keep the original honest error.
            return first
        }

        val chatQueries = TelegramSendPlanner.chatSearchQueries(chat)
        val decision = AppNavigationRecovery.recoverNavigation(
            isRecovered = {
                TelegramChatContext.isNavigableForChatOpen(liveNodes(service), chatQueries)
            },
            pressBack = { service.performGlobalBack() },
            settle = { ms -> delay(ms) },
            relaunchAlreadyUsed = false,
        )
        recoveryLog += AppNavigationRecovery.formatSteps(decision.steps)
        for (line in recoveryLog) {
            VoxDebugLog.i(AppNavigationRecovery.LOG_TAG, line)
        }

        if (decision.back.recovered) {
            VoxDebugLog.i(
                AppNavigationRecovery.LOG_TAG,
                "back_unwind recovered after ${decision.back.backsPressed} press(es) — retry send",
            )
            val afterBack = composeAndSend(service, chat, body, normalized.swapped)
            if (afterBack.ok) return afterBack
            recoveryLog += "retry_after_back: fail"
        }

        if (decision.shouldCleanRelaunch) {
            VoxDebugLog.i(
                AppNavigationRecovery.LOG_TAG,
                "clean_relaunch: home + relaunch (${AppNavigationRecovery.CLEAN_RELAUNCH_FLAGS_DOC})",
            )
            service.performGlobalHome()
            delay(AppNavigationRecovery.BACK_SETTLE_MS)
            val relaunch = openTelegramInternal(cleanRelaunch = true)
            recoveryLog += if (relaunch.ok) {
                "relaunch: ok"
            } else {
                "relaunch: fail ${relaunch.message}"
            }
            if (!relaunch.ok) {
                return failureWithContext(
                    service = service,
                    reason = "$MSG_OPENED_CONTINUE ${relaunch.message}",
                    recoveryLog = recoveryLog,
                    chat = chat,
                )
            }
            // Exactly one full retry — no further relaunch.
            val retry = sendMessageAttempt(
                chat = chat,
                body = body,
                swapped = normalized.swapped,
                cleanRelaunch = false,
                skipOpen = false,
            )
            if (retry.ok) return retry
            recoveryLog += "retry_after_relaunch: fail"
            return failureWithContext(
                service = serviceProvider(),
                reason = retry.message,
                recoveryLog = recoveryLog,
                chat = chat,
            )
        }

        return failureWithContext(
            service = service,
            reason = first.message,
            recoveryLog = recoveryLog,
            chat = chat,
        )
    }

    /**
     * One send attempt. When [skipOpen] is true, assumes Telegram is already foreground.
     */
    private suspend fun sendMessageAttempt(
        chat: String,
        body: String,
        swapped: Boolean,
        cleanRelaunch: Boolean,
        skipOpen: Boolean = false,
    ): Result {
        if (!skipOpen) {
            val open = openTelegramInternal(cleanRelaunch = cleanRelaunch)
            if (!open.ok) return open
        }

        val service = serviceProvider()
            ?: return Result(false, "$MSG_OPENED_CONTINUE ${MSG_A11Y_REQUIRED}")

        delay(SCREEN_SETTLE_MS)
        return composeAndSend(service, chat, body, swapped)
    }

    private suspend fun composeAndSend(
        service: VoxAccessibilityService,
        chat: String,
        body: String,
        swapped: Boolean,
    ): Result {
        val chatQueries = TelegramSendPlanner.chatSearchQueries(chat)
        // Reacquire preferred Telegram window before any identity decision.
        val nodes = liveNodes(service)

        // Ambiguous list / bubble-only before navigation: clarify, do not draft.
        val preNav = TelegramChatContext.evaluateRecipient(nodes, chatQueries)
        if (
            preNav.status == TelegramChatContext.RecipientStatus.AMBIGUOUS ||
            preNav.status == TelegramChatContext.RecipientStatus.BUBBLE_ONLY
        ) {
            VoxDebugLog.w(TAG, "recipient gate pre-nav ${preNav.status} ${preNav.diagnostics}")
            return Result(false, formatRecipientGateFailure(chat, preNav))
        }

        // Fast path: unique header already in the target chat — do not break context.
        if (TelegramChatContext.isAlreadyInTargetChat(nodes, chatQueries)) {
            VoxDebugLog.i(TAG, "context: already in target chat — skip search ${preNav.diagnostics}")
            return typeMessageAndSend(service, chat, body, chatQueries)
        }

        // 1) Try to open chat from the visible chat list (no search).
        var opened = openUniqueChatRow(service, chatQueries, excludeEditable = true)
        when (opened.status) {
            TelegramChatContext.RecipientStatus.AMBIGUOUS,
            TelegramChatContext.RecipientStatus.BUBBLE_ONLY,
            -> {
                VoxDebugLog.w(TAG, "recipient gate list ${opened.status} ${opened.diagnostics}")
                return Result(false, formatRecipientGateFailure(chat, opened))
            }
            else -> Unit
        }
        // allowsTypeOrSend only after post-click header rematch — click alone is not enough.
        var chatOpened = opened.allowsTypeOrSend

        // 2) Otherwise open search and type the CHAT name only — never the message body.
        if (!chatOpened) {
            if (!ensureSearchOpen(service)) {
                return Result(
                    false,
                    "$MSG_OPENED_CONTINUE Неожиданное окно Telegram: нет поиска и чата. " +
                        MSG_SEND_NOT_CONFIRMED,
                )
            }
            delay(250)
            val searchField = findSearchFieldId(service)
                ?: return Result(
                    false,
                    "$MSG_OPENED_CONTINUE Не найдено поле поиска. Чат не открыт. " +
                        MSG_SEND_NOT_CONFIRMED,
                )
            val searchText = TelegramSendPlanner.searchQuery(chat, body)
            if (searchText != chat && !swapped) {
                return Result(
                    false,
                    "$MSG_OPENED_CONTINUE Внутренняя ошибка: в поиск попал не chat.",
                )
            }
            if (!service.performSetText(searchField, searchText)) {
                return Result(
                    false,
                    "$MSG_OPENED_CONTINUE Не удалось ввести запрос в поиск Telegram.",
                )
            }
            delay(450)
            // Reacquire window after search results populate.
            val searchNodes = liveNodes(service)
            val searchEvidence = TelegramChatContext.evaluateRecipient(searchNodes, chatQueries)
            if (
                searchEvidence.status == TelegramChatContext.RecipientStatus.AMBIGUOUS ||
                searchEvidence.status == TelegramChatContext.RecipientStatus.BUBBLE_ONLY
            ) {
                VoxDebugLog.w(
                    TAG,
                    "recipient gate search ${searchEvidence.status} ${searchEvidence.diagnostics}",
                )
                return Result(false, formatRecipientGateFailure(chat, searchEvidence))
            }
            opened = openUniqueChatRow(
                service,
                chatQueries,
                excludeEditable = true,
                excludeNodeId = searchField,
            )
            if (
                opened.status == TelegramChatContext.RecipientStatus.AMBIGUOUS ||
                opened.status == TelegramChatContext.RecipientStatus.BUBBLE_ONLY
            ) {
                return Result(false, formatRecipientGateFailure(chat, opened))
            }
            chatOpened = opened.allowsTypeOrSend
            if (!chatOpened) {
                return Result(
                    false,
                    "$MSG_OPENED_CONTINUE Чат не найден как уникальный результат поиска. " +
                        MSG_SEND_NOT_CONFIRMED,
                )
            }
        }

        return typeMessageAndSend(service, chat, body, chatQueries)
    }

    private suspend fun typeMessageAndSend(
        service: VoxAccessibilityService,
        chat: String,
        body: String,
        chatQueries: List<String> = TelegramSendPlanner.chatSearchQueries(chat),
    ): Result {
        // Gate 1: unique recipient before entering text.
        val beforeType = requireUniqueRecipient(service, chatQueries, "before_type")
        if (beforeType != null) {
            return Result(false, formatRecipientGateFailure(chat, beforeType))
        }

        val messageField = findMessageFieldId(service)
            ?: return Result(
                false,
                "$MSG_OPENED_CONTINUE Чат не открыт как экран переписки " +
                    "(нет поля «Сообщение»). $MSG_SEND_NOT_CONFIRMED",
            )

        val messageText = TelegramSendPlanner.messageBody(chat, body)
        if (!service.performSetText(messageField, messageText)) {
            return Result(
                false,
                "$MSG_OPENED_CONTINUE Не удалось вставить текст в поле сообщения.",
            )
        }

        // Snapshot transcript occurrence count BEFORE Send so a repeat of the
        // same text in an earlier bubble still verifies via afterCount > before.
        val beforeCount = countMessageInChat(service, messageText)

        val sendMatch = findSendButtonWithPolling(service)
            ?: return Result(
                false,
                "$MSG_OPENED_CONTINUE Кнопка Отправить не найдена. $MSG_SEND_NOT_CONFIRMED",
            )

        // Gate 2: reacquire + unique recipient immediately before Send.
        val beforeSend = requireUniqueRecipient(service, chatQueries, "before_send")
        if (beforeSend != null) {
            VoxDebugLog.w(
                TAG,
                "recipient switched or unverified after type — abort send ${beforeSend.diagnostics}",
            )
            return Result(false, formatRecipientGateFailure(chat, beforeSend, afterTyping = true))
        }

        // Task/action start for timestamp correlation (messengers / notes / tasks).
        val sendStartedAt = Instant.now()
        val clicked = clickSendButton(service, sendMatch)
        if (!clicked) {
            VoxDebugLog.w(
                TAG,
                "sendButton click failed id=${sendMatch.nodeId} method=${sendMatch.method.name.lowercase()}",
            )
            return Result(
                false,
                "$MSG_OPENED_CONTINUE ${TelegramSendClickPolicy.MSG_TYPED_BUT_NOT_SENT}.",
            )
        }
        delay(TelegramSendClickPolicy.POST_CLICK_VERIFY_MS)

        var verify = verifySendGoalState(service, messageText, beforeCount, sendStartedAt)
        if (verify.confirmed) {
            // Goal text can land in a wrong chat; require recipient still matches.
            val afterSendRecipient = requireUniqueRecipient(service, chatQueries, "after_send")
            if (afterSendRecipient != null) {
                VoxDebugLog.w(
                    TAG,
                    "send goal ok but recipient unverified ${afterSendRecipient.diagnostics}",
                )
                return Result(
                    false,
                    formatRecipientGateFailure(chat, afterSendRecipient, afterTyping = true),
                )
            }
            VoxDebugLog.i(TAG, "sendButton verified ok ${verify.breakdown}")
            TalkBackBridge.announce(service, "Текст отправлен в чат $chat")
            return Result(true, MSG_SEND_VERIFIED)
        }

        if (
            TelegramSendClickPolicy.shouldRetrySend(
                composerStillHasText = verify.composerStuck,
                attachSheetOpen = verify.attachOpen,
                gestureRetriesAlready = 0,
                onChatList = verify.onChatList,
                sendAlreadyConfirmed = false,
            )
        ) {
            if (verify.attachOpen && verify.composerStuck) {
                VoxDebugLog.i(TAG, "sendButton opened attach sheet — dismiss via Back")
                runCatching {
                    service.performGlobalAction(
                        android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK,
                    )
                }
                delay(TelegramSendClickPolicy.POST_CLICK_VERIFY_MS)
            } else if (verify.attachOpen && !verify.composerStuck) {
                // Cleared composer + sheet flag: prefer not leaving the chat via Back
                // unless the sheet is still covering a stuck draft. Re-check only.
                VoxDebugLog.i(
                    TAG,
                    "sendButton attachOpen but composer empty — skip Back, recheck",
                )
            }

            verify = verifySendGoalState(service, messageText, beforeCount, sendStartedAt)
            if (verify.confirmed) {
                val afterRecheck = requireUniqueRecipient(service, chatQueries, "after_recheck")
                if (afterRecheck != null) {
                    return Result(
                        false,
                        formatRecipientGateFailure(chat, afterRecheck, afterTyping = true),
                    )
                }
                VoxDebugLog.i(TAG, "sendButton verified ok after recheck ${verify.breakdown}")
                TalkBackBridge.announce(service, "Текст отправлен в чат $chat")
                return Result(true, MSG_SEND_VERIFIED)
            }

            // Gate before retry Send: never press Send in a switched chat.
            val beforeRetry = requireUniqueRecipient(service, chatQueries, "before_send_retry")
            if (beforeRetry != null) {
                VoxDebugLog.w(
                    TAG,
                    "recipient gate blocks send retry ${beforeRetry.diagnostics}",
                )
                return Result(
                    false,
                    formatRecipientGateFailure(chat, beforeRetry, afterTyping = true),
                )
            }

            // Fresh rematch only — NEVER fall back to stale distilled Send bounds
            // (chat list / profile tab false taps caused triple-sends in 0.23.0).
            val retryMatch = findSendButtonWithPolling(service)
            val mayClick = TelegramSendClickPolicy.mayClickStaleSendBounds(
                freshMatchFound = retryMatch != null,
                onChatList = verify.onChatList,
                sendAlreadyConfirmed = false,
            )
            if (retryMatch != null && mayClick) {
                VoxDebugLog.i(
                    TAG,
                    "sendButton retry after verify fail ${verify.breakdown} " +
                        "id=${retryMatch.nodeId} method=${retryMatch.method.name.lowercase()}",
                )
                if (!clickSendButton(service, retryMatch) && retryMatch.hasBounds) {
                    service.performGestureTapAt(
                        retryMatch.left,
                        retryMatch.top,
                        retryMatch.right,
                        retryMatch.bottom,
                    )
                }
                delay(TelegramSendClickPolicy.POST_CLICK_VERIFY_MS)
                verify = verifySendGoalState(service, messageText, beforeCount, sendStartedAt)
            } else {
                VoxDebugLog.w(
                    TAG,
                    "sendButton retry skipped " +
                        "freshMatch=${retryMatch != null} ${verify.breakdown}",
                )
            }
        }

        if (verify.confirmed) {
            val afterRetry = requireUniqueRecipient(service, chatQueries, "after_retry")
            if (afterRetry != null) {
                return Result(
                    false,
                    formatRecipientGateFailure(chat, afterRetry, afterTyping = true),
                )
            }
            VoxDebugLog.i(TAG, "sendButton verified ok ${verify.breakdown}")
            TalkBackBridge.announce(service, "Текст отправлен в чат $chat")
            return Result(true, MSG_SEND_VERIFIED)
        }

        val detail = TelegramSendClickPolicy.failureDetail(
            attachSheetOpen = verify.attachOpen,
            composerStillHasText = verify.composerStuck,
            onChatList = verify.onChatList,
            sendClickSucceeded = true,
            composerCleared = !verify.composerStuck,
        )
        val avoidBlindResend = !verify.composerStuck
        return Result(
            false,
            buildString {
                append(MSG_OPENED_CONTINUE)
                append(' ')
                if (verify.composerStuck) {
                    append(TelegramSendClickPolicy.MSG_TYPED_BUT_NOT_SENT)
                    append(" ($detail). ")
                } else {
                    append("Отправка не подтверждена в ленте чата ($detail). ")
                }
                append(MSG_SEND_NOT_CONFIRMED)
                if (avoidBlindResend) {
                    append(' ')
                    append(TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY)
                }
            },
        )
    }

    /**
     * @return non-null evidence when the gate blocks type/send.
     */
    private fun requireUniqueRecipient(
        service: VoxAccessibilityService,
        chatQueries: List<String>,
        phase: String,
    ): TelegramChatContext.RecipientEvidence? {
        val nodes = liveNodes(service)
        val evidence = TelegramChatContext.evaluateRecipient(nodes, chatQueries)
        if (evidence.allowsTypeOrSend) {
            VoxDebugLog.i(TAG, "recipient ok phase=$phase ${evidence.diagnostics}")
            return null
        }
        VoxDebugLog.w(TAG, "recipient gate phase=$phase ${evidence.status} ${evidence.diagnostics}")
        return evidence
    }

    private fun formatRecipientGateFailure(
        chat: String,
        evidence: TelegramChatContext.RecipientEvidence,
        afterTyping: Boolean = false,
    ): String {
        val base = when (evidence.status) {
            TelegramChatContext.RecipientStatus.AMBIGUOUS,
            TelegramChatContext.RecipientStatus.BUBBLE_ONLY,
            -> MSG_RECIPIENT_AMBIGUOUS
            else -> MSG_RECIPIENT_UNVERIFIED
        }
        // Keep chat name for the model (not read aloud as a screen dump); diagnostics
        // stay privacy-safe (ids/classes/sizes only).
        return buildString {
            append(MSG_OPENED_CONTINUE)
            append(' ')
            append(base)
            append(" chat_query_len=").append(chat.trim().length)
            append(' ')
            append(evidence.diagnostics)
            if (
                afterTyping &&
                !contains(TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY)
            ) {
                append(' ')
                append(TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY)
            }
        }
    }

    /**
     * Resolve a unique row, click it, reacquire the window, and rematch header
     * evidence to the intended chat. A successful click alone is not enough.
     */
    private suspend fun openUniqueChatRow(
        service: VoxAccessibilityService,
        queries: List<String>,
        excludeEditable: Boolean,
        excludeNodeId: Int? = null,
    ): TelegramChatContext.RecipientEvidence {
        val before = liveNodes(service)
        val resolved = TelegramChatContext.resolveUniqueChatRow(
            nodes = before,
            chatQueries = queries,
            excludeNodeId = excludeNodeId,
        )
        when (resolved?.status) {
            TelegramChatContext.RecipientStatus.AMBIGUOUS -> {
                return TelegramChatContext.RecipientEvidence(
                    status = TelegramChatContext.RecipientStatus.AMBIGUOUS,
                    matchCount = resolved.matchCount,
                    role = TelegramChatContext.EvidenceRole.RESULT_ROW,
                    diagnostics = resolved.diagnostics,
                )
            }
            TelegramChatContext.RecipientStatus.UNIQUE -> Unit
            else -> {
                return TelegramChatContext.RecipientEvidence(
                    status = TelegramChatContext.RecipientStatus.MISSING,
                    diagnostics = resolved?.diagnostics
                        ?: TelegramChatContext.privacySafeDiagnostics(before, emptyList(), "no_row"),
                )
            }
        }
        val node = resolved.node
            ?: return TelegramChatContext.RecipientEvidence(
                status = TelegramChatContext.RecipientStatus.MISSING,
                diagnostics = resolved.diagnostics,
            )
        if (excludeEditable && node.editable) {
            return TelegramChatContext.RecipientEvidence(
                status = TelegramChatContext.RecipientStatus.MISSING,
                diagnostics = TelegramChatContext.privacySafeDiagnostics(
                    before,
                    listOf(node),
                    "row_editable",
                ),
            )
        }
        val clicked = service.performSemanticClick(
            nodeId = node.id,
            fallbackLeft = node.left,
            fallbackTop = node.top,
            fallbackRight = node.right,
            fallbackBottom = node.bottom,
        )
        if (!clicked) {
            return TelegramChatContext.RecipientEvidence(
                status = TelegramChatContext.RecipientStatus.MISSING,
                diagnostics = TelegramChatContext.privacySafeDiagnostics(
                    before,
                    listOf(node),
                    "row_click_failed",
                ),
            )
        }
        delay(SCREEN_SETTLE_MS)
        val after = liveNodes(service)
        val rematch = TelegramChatContext.rematchResolvedChat(after, queries, node)
        if (!rematch.allowsTypeOrSend) {
            VoxDebugLog.w(
                TAG,
                "post-click rematch failed ${rematch.status} ${rematch.diagnostics}",
            )
        }
        return rematch
    }

    private data class SendVerifyState(
        val confirmed: Boolean,
        val composerStuck: Boolean,
        val attachOpen: Boolean,
        val onChatList: Boolean,
        val afterCount: Int,
        val composerVisibleAndEmpty: Boolean,
        val timeCorrelation: GoalTimestampVerifier.CorrelationResult?,
        val breakdown: String,
    )

    private fun verifySendGoalState(
        service: VoxAccessibilityService,
        messageText: String,
        beforeCount: Int,
        sendStartedAt: Instant,
        now: Instant = Instant.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): SendVerifyState {
        val nodes = liveNodes(service)
        val labels = nodes.flatMap { listOf(it.text, it.desc) }
        val editableFlags = nodes.flatMap { listOf(it.editable, it.editable) }
        val editableTexts = nodes.map { it.text }
        val composerStuck = TelegramSendClickPolicy.composerStillHasMessage(
            editableTexts = editableTexts,
            messageText = messageText,
        )
        val composerVisible = TelegramChatContext.findMessageComposer(nodes) != null
        val composerVisibleAndEmpty = composerVisible && !composerStuck
        val attachOpen = TelegramSendClickPolicy.looksLikeAttachSheetOpen(
            nodeLabels = labels,
            composerVisibleAndEmpty = composerVisibleAndEmpty,
        )
        val onChatList = TelegramSendClickPolicy.looksLikeChatListScreen(labels)
        val afterCount = TelegramSendClickPolicy.countMessageInChat(
            nodeLabels = labels,
            messageText = messageText,
            editableFlags = editableFlags,
        )
        val timeCorrelation = TelegramSendClickPolicy.correlateSendTimestamp(
            nodeLabels = labels,
            messageText = messageText,
            taskStartedAt = sendStartedAt,
            editableFlags = editableFlags,
            now = now,
            zone = zone,
        )
        val confirmed = TelegramSendClickPolicy.sendLooksSuccessful(
            editableTexts = editableTexts,
            messageText = messageText,
            nodeLabels = labels,
            editableFlags = editableFlags,
            messageCountBefore = beforeCount,
            messageCountAfter = afterCount,
            composerVisibleAndEmpty = composerVisibleAndEmpty,
            taskStartedAt = sendStartedAt,
            now = now,
            zone = zone,
            timeCorrelation = timeCorrelation,
        )
        val breakdown = timeCorrelation.logSummary(
            beforeCount = beforeCount,
            afterCount = afterCount,
            composerEmpty = composerVisibleAndEmpty,
        ) + " composerStuck=$composerStuck attachOpen=$attachOpen onChatList=$onChatList"
        return SendVerifyState(
            confirmed = confirmed,
            composerStuck = composerStuck,
            attachOpen = attachOpen,
            onChatList = onChatList,
            afterCount = afterCount,
            composerVisibleAndEmpty = composerVisibleAndEmpty,
            timeCorrelation = timeCorrelation,
            breakdown = breakdown,
        )
    }

    private fun countMessageInChat(service: VoxAccessibilityService, messageText: String): Int {
        val nodes = liveNodes(service)
        val labels = nodes.flatMap { listOf(it.text, it.desc) }
        val editableFlags = nodes.flatMap { listOf(it.editable, it.editable) }
        return TelegramSendClickPolicy.countMessageInChat(
            nodeLabels = labels,
            messageText = messageText,
            editableFlags = editableFlags,
        )
    }

    private fun clickSendButton(
        service: VoxAccessibilityService,
        sendMatch: TelegramSendButtonFinder.Match,
    ): Boolean {
        val ok = service.performSemanticClick(
            nodeId = sendMatch.nodeId,
            fallbackLeft = sendMatch.left.takeIf { sendMatch.hasBounds },
            fallbackTop = sendMatch.top.takeIf { sendMatch.hasBounds },
            fallbackRight = sendMatch.right.takeIf { sendMatch.hasBounds },
            fallbackBottom = sendMatch.bottom.takeIf { sendMatch.hasBounds },
        )
        if (ok) return true
        // Last resort: direct gesture even when rematch + semantic click both failed.
        if (sendMatch.hasBounds) {
            VoxDebugLog.i(
                TAG,
                "sendButton semantic click failed — direct gesture " +
                    "id=${sendMatch.nodeId} method=${sendMatch.method.name.lowercase()}",
            )
            return service.performGestureTapAt(
                sendMatch.left,
                sendMatch.top,
                sendMatch.right,
                sendMatch.bottom,
            )
        }
        return false
    }

    private fun failureWithContext(
        service: VoxAccessibilityService?,
        reason: String,
        recoveryLog: List<String>,
        chat: String,
    ): Result {
        val nodes = service?.let { liveNodes(it) }.orEmpty()
        val pkg = service?.lastSnapshotPackage()
        val message = ScreenFailureContext.format(
            reason = reason.ifBlank {
                "$MSG_OPENED_CONTINUE Не удалось отправить в «$chat» после recovery."
            },
            packageName = pkg,
            nodes = nodes,
            recoverySteps = recoveryLog,
            extraHint = "Оцени контекст через read_screen; попробуй navigate_back / open_app.",
        )
        VoxDebugLog.w(AppNavigationRecovery.LOG_TAG, "exhausted: $message")
        return Result(false, message)
    }

    private suspend fun ensureSearchOpen(service: VoxAccessibilityService): Boolean {
        if (findSearchFieldId(service) != null) return true
        val searchButton = findNodeIdContaining(service, listOf("поиск", "search"))
            ?: liveNodes(service).firstOrNull { node ->
                node.clickable && (
                    node.viewId?.contains("search", ignoreCase = true) == true ||
                        node.desc?.contains("search", ignoreCase = true) == true ||
                        node.desc?.contains("поиск", ignoreCase = true) == true
                    )
            }?.id
        if (searchButton != null) {
            service.performSemanticClick(searchButton)
            delay(350)
            return findSearchFieldId(service) != null ||
                TelegramChatContext.findSearchAffordance(liveNodes(service)) != null
        }
        return false
    }

    private fun findSearchFieldId(service: VoxAccessibilityService): Int? {
        val editable = liveNodes(service).filter { it.editable }
        return editable.firstOrNull { node ->
            val hay = listOfNotNull(node.text, node.desc, node.viewId).joinToString(" ")
            TelegramSendPlanner.looksLikeSearchField(hay)
        }?.id
    }

    private fun findMessageFieldId(service: VoxAccessibilityService): Int? =
        TelegramChatContext.findMessageComposer(liveNodes(service))?.id

    private fun liveNodes(service: VoxAccessibilityService): List<ScreenDistiller.DistilledNode> {
        // Same preferred non-Vox window as clicks / read_screen — never the overlay tree.
        return service.currentDistilledNodes()
    }

    private fun findNodeIdContaining(
        service: VoxAccessibilityService,
        queries: List<String>,
    ): Int? {
        val lowered = queries.map { it.lowercase() }
        return liveNodes(service).firstOrNull { node ->
            val hay = listOfNotNull(node.text, node.desc, node.viewId).joinToString(" ").lowercase()
            lowered.any { hay.contains(it) }
        }?.id
    }

    /**
     * Telegram animates mic → Send after SET_TEXT; poll until the control appears
     * (label / viewId / geometric fallback beside the composer).
     */
    private suspend fun findSendButtonWithPolling(
        service: VoxAccessibilityService,
    ): TelegramSendButtonFinder.Match? {
        val deadline = android.os.SystemClock.elapsedRealtime() + TelegramSendButtonFinder.POLL_TIMEOUT_MS
        var attempt = 0
        var lastViews: List<TelegramSendButtonFinder.NodeView> = emptyList()
        while (true) {
            attempt++
            val views = TelegramSendButtonFinder.fromDistilled(liveNodes(service))
            lastViews = views
            val match = TelegramSendButtonFinder.find(views)
            if (match != null) {
                VoxDebugLog.i(
                    TAG,
                    "sendButton matched id=${match.nodeId} method=${match.method.name.lowercase()} " +
                        "attempt=$attempt",
                )
                return match
            }
            val now = android.os.SystemClock.elapsedRealtime()
            if (now >= deadline) break
            delay(TelegramSendButtonFinder.POLL_INTERVAL_MS)
        }
        VoxDebugLog.w(
            TAG,
            "sendButton not found after ${TelegramSendButtonFinder.POLL_TIMEOUT_MS}ms " +
                "attempts=$attempt row=${TelegramSendButtonFinder.rowDiagnostics(lastViews)}",
        )
        return null
    }

    companion object {
        private const val TAG = "Telegram"

        const val TELEGRAM_PACKAGE = "org.telegram.messenger"
        const val TELEGRAM_WEB_PACKAGE = "org.telegram.messenger.web"
        const val TELEGRAM_X_PACKAGE = "org.thunderdog.challegram"

        val TELEGRAM_PACKAGES = listOf(
            TELEGRAM_PACKAGE,
            TELEGRAM_WEB_PACKAGE,
            TELEGRAM_X_PACKAGE,
        )

        const val MSG_OPENED = "Telegram открыт"
        const val MSG_RELAUNCHED = "Telegram перезапущен (clean relaunch)"
        const val MSG_OPENED_CONTINUE = "Открыт Telegram — продолжаю через экран."
        const val MSG_A11Y_REQUIRED =
            "Сервис доступности Vox не активен — автоматическая отправка невозможна."
        const val MSG_SEND_NOT_CONFIRMED =
            "Не удалось отправить автоматически. Не сообщай пользователю, что сообщение отправлено."
        const val MSG_SEND_VERIFIED =
            "Текст убран из поля ввода после Отправить — похоже, сообщение ушло. " +
                "Если нужно, проверь чат через read_screen."

        /**
         * Ambiguous recipient (duplicate chat names or name only in a bubble).
         * Ask the user which chat; never claim a draft was written or Send pressed.
         */
        const val MSG_RECIPIENT_AMBIGUOUS =
            "Несколько чатов подходят под запрос или имя видно только в сообщении. " +
                "Уточни у пользователя, какой именно чат имеется в виду. " +
                "Черновик не создан, Отправить не нажата. " +
                MSG_SEND_NOT_CONFIRMED

        /**
         * Active chat switched / header missing after type or before Send.
         * Abort without sending or retrying into the other chat.
         */
        const val MSG_RECIPIENT_UNVERIFIED =
            "Получатель не подтверждён в активном окне Telegram " +
                "(чат сменился, заголовок скрыт или не совпадает). " +
                "Отправка прервана, повтор в другой чат не выполнялся. " +
                MSG_SEND_NOT_CONFIRMED + " " +
                TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY

        /** Legacy / forbidden success copy — must never be returned by [sendMessage]. */
        const val FORBIDDEN_FAKE_SUCCESS = "Сообщение отправлено"

        fun isRecipientGateFailure(message: String): Boolean =
            message.contains(MSG_RECIPIENT_AMBIGUOUS) ||
                message.contains(MSG_RECIPIENT_UNVERIFIED) ||
                message.contains("recipient gate", ignoreCase = true) ||
                message.contains("Получатель не подтверждён") ||
                message.contains("Уточни у пользователя, какой именно чат")

        private const val OPEN_SETTLE_MS = 800L
        private const val SCREEN_SETTLE_MS = 500L
    }
}
