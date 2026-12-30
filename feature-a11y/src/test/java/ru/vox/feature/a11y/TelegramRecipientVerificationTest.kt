package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression fixtures for OpenSpec verify-telegram-recipient:
 * duplicate names, bubble-only matches, unique exact matches,
 * similar-but-different names, app/chat switches, stale click bounds.
 */
class TelegramRecipientVerificationTest {

    @Test
    fun twoChatsNamedMama_areAmbiguous_noUniqueRow() {
        val nodes = listOf(
            node(1, text = "Поиск", editable = true, clickable = true),
            node(2, text = "Мама", clickable = true, editable = false, top = 200, bottom = 280),
            node(3, text = "Привет", clickable = false, top = 210, bottom = 250, row = "Мама Привет"),
            node(4, text = "Мама", clickable = true, editable = false, top = 300, bottom = 380),
            node(5, text = "Ок", clickable = false, top = 310, bottom = 350, row = "Мама Ок"),
        )
        val queries = listOf("Мама")
        val evidence = TelegramChatContext.evaluateRecipient(nodes, queries)
        assertEquals(TelegramChatContext.RecipientStatus.AMBIGUOUS, evidence.status)
        assertNull(TelegramChatContext.resolveUniqueChatRow(nodes, queries)?.node)
        assertFalse(TelegramChatContext.isAlreadyInTargetChat(nodes, queries))
    }

    @Test
    fun mamaOnlyInBubble_ofDifferentChat_isBubbleOnly_notTarget() {
        val nodes = listOf(
            node(1, text = "Папа", editable = false, clickable = false, top = 40, bottom = 100),
            node(2, text = "Вчера", editable = false, top = 160, bottom = 190),
            node(3, text = "Мама", editable = false, clickable = false, top = 220, bottom = 280),
            node(4, text = "Сообщение", desc = "Message", cls = "EditText", editable = true, top = 1800),
        )
        val queries = listOf("Мама")
        val evidence = TelegramChatContext.evaluateRecipient(nodes, queries)
        assertEquals(TelegramChatContext.RecipientStatus.BUBBLE_ONLY, evidence.status)
        assertFalse(TelegramChatContext.isAlreadyInTargetChat(nodes, queries))
        assertNull(TelegramChatContext.findMatchingChatTitle(nodes, queries))
        assertFalse(evidence.allowsTypeOrSend)
    }

    @Test
    fun uniqueExactMamaHeader_withComposer_isVerified() {
        val nodes = listOf(
            node(1, text = "Мама", editable = false, clickable = true, top = 40, bottom = 100),
            node(2, text = "Привет от мамы давно", editable = false, top = 400, bottom = 480),
            node(3, text = "Сообщение", desc = "Message", cls = "EditText", editable = true, top = 1800),
            node(4, desc = "Отправить", clickable = true, top = 1800, bottom = 1900),
        )
        val queries = listOf("Мама")
        val evidence = TelegramChatContext.evaluateRecipient(nodes, queries)
        assertEquals(TelegramChatContext.RecipientStatus.UNIQUE, evidence.status)
        assertTrue(evidence.allowsTypeOrSend)
        assertTrue(TelegramChatContext.isAlreadyInTargetChat(nodes, queries))
        assertNotNull(TelegramChatContext.findMatchingChatTitle(nodes, queries))
    }

    @Test
    fun mamaVsMamaNadi_exactQueryDoesNotPickLongerName() {
        val nodes = listOf(
            node(1, text = "Поиск", editable = true),
            node(2, text = "Мама Нади", clickable = true, editable = false, top = 200, bottom = 280),
            node(3, text = "ок", clickable = false, row = "Мама Нади ок"),
        )
        val queries = listOf("Мама")
        val evidence = TelegramChatContext.evaluateRecipient(nodes, queries)
        assertTrue(
            evidence.status == TelegramChatContext.RecipientStatus.MISSING ||
                evidence.status == TelegramChatContext.RecipientStatus.AMBIGUOUS,
        )
        assertNull(TelegramChatContext.resolveUniqueChatRow(nodes, queries)?.node)
        assertFalse(evidence.allowsTypeOrSend)
    }

    @Test
    fun mamaNadiQuery_matchesMamaNadi_notPlainMama() {
        val nodes = listOf(
            node(1, text = "Поиск", editable = true),
            node(2, text = "Мама", clickable = true, editable = false, top = 200, bottom = 280),
            node(3, text = "Мама Нади", clickable = true, editable = false, top = 300, bottom = 380),
        )
        val row = TelegramChatContext.resolveUniqueChatRow(nodes, listOf("Мама Нади"))
        assertNotNull(row?.node)
        assertEquals("Мама Нади", row!!.node!!.text)
        assertEquals(TelegramChatContext.RecipientStatus.UNIQUE, row.status)
    }

    @Test
    fun openChatSwitchedAfterDraft_beforeSend_isMismatch() {
        // Intended «Мама», but active header is now «Папа» (user/system switched).
        val nodes = listOf(
            node(1, text = "Папа", editable = false, clickable = false, top = 40, bottom = 100),
            node(2, text = "привет мам", editable = false, top = 300, bottom = 360),
            node(
                3,
                text = "Черновик для мамы",
                desc = "Message",
                cls = "EditText",
                editable = true,
                top = 1800,
            ),
            node(4, desc = "Отправить", clickable = true, top = 1800),
        )
        val evidence = TelegramChatContext.evaluateRecipient(nodes, listOf("Мама"))
        assertTrue(
            evidence.status == TelegramChatContext.RecipientStatus.MISMATCH ||
                evidence.status == TelegramChatContext.RecipientStatus.BUBBLE_ONLY ||
                evidence.status == TelegramChatContext.RecipientStatus.MISSING,
        )
        assertFalse(evidence.allowsTypeOrSend)
        assertFalse(TelegramChatContext.shouldAttemptSend(nodes, listOf("Мама")))
    }

    @Test
    fun appSwitch_foreignPackageNodes_missingEvidence() {
        val nodes = listOf(
            node(
                1,
                text = "Clock",
                editable = false,
                packageName = "com.android.deskclock",
                top = 40,
            ),
            node(
                2,
                text = "Мама",
                editable = false,
                packageName = "com.android.deskclock",
                top = 200,
            ),
        )
        val evidence = TelegramChatContext.evaluateRecipient(nodes, listOf("Мама"))
        assertEquals(TelegramChatContext.RecipientStatus.MISSING, evidence.status)
        assertFalse(evidence.allowsTypeOrSend)
    }

    @Test
    fun staleClickBounds_withoutUniqueRematch_areRejected() {
        val beforeClick = listOf(
            node(1, text = "Мама", clickable = true, editable = false, left = 10, top = 200, right = 400, bottom = 280),
        )
        val afterNavigation = listOf(
            // Same bounds recycled for a different chat row after list scroll.
            node(1, text = "Папа", clickable = true, editable = false, left = 10, top = 200, right = 400, bottom = 280),
            node(2, text = "Сообщение", desc = "Message", cls = "EditText", editable = true, top = 1800),
        )
        val picked = TelegramChatContext.resolveUniqueChatRow(beforeClick, listOf("Мама"))
        assertNotNull(picked?.node)
        val rematch = TelegramChatContext.rematchResolvedChat(
            nodes = afterNavigation,
            expectedQueries = listOf("Мама"),
            previous = picked!!.node!!,
        )
        assertFalse(rematch.allowsTypeOrSend)
        assertTrue(
            rematch.status == TelegramChatContext.RecipientStatus.MISMATCH ||
                rematch.status == TelegramChatContext.RecipientStatus.MISSING ||
                rematch.status == TelegramChatContext.RecipientStatus.STALE_CLICK,
        )
    }

    @Test
    fun uniqueSavedMessages_stillWorksWithoutExtraQuestions() {
        val nodes = listOf(
            node(1, text = "Избранное", editable = false, top = 40, bottom = 100),
            node(2, text = "Сообщение", desc = "Message", cls = "EditText", editable = true, top = 1800),
        )
        val queries = TelegramSendPlanner.chatSearchQueries("Избранное")
        val evidence = TelegramChatContext.evaluateRecipient(nodes, queries)
        assertEquals(TelegramChatContext.RecipientStatus.UNIQUE, evidence.status)
        assertTrue(TelegramChatContext.isAlreadyInTargetChat(nodes, queries))
    }

    @Test
    fun headerWithOnlineStatusSuffix_stillExactMatch() {
        val nodes = listOf(
            node(1, text = "Мама, в сети", editable = false, top = 40, bottom = 100),
            node(2, text = "Сообщение", desc = "Message", cls = "EditText", editable = true, top = 1800),
        )
        val evidence = TelegramChatContext.evaluateRecipient(nodes, listOf("Мама"))
        assertEquals(TelegramChatContext.RecipientStatus.UNIQUE, evidence.status)
        assertTrue(evidence.allowsTypeOrSend)
    }

    @Test
    fun privacySafeDiagnostics_omitNamesAndMessageText() {
        val nodes = listOf(
            node(1, text = "СекретноеИмя", cls = "TextView", viewId = "action_bar_title", top = 40, bottom = 90),
            node(2, text = "Текст сообщения", editable = false, top = 300),
            node(3, text = "Сообщение", cls = "EditText", editable = true, top = 1800),
        )
        val evidence = TelegramChatContext.evaluateRecipient(nodes, listOf("СекретноеИмя"))
        val diag = evidence.diagnostics
        assertFalse(diag.contains("СекретноеИмя"))
        assertFalse(diag.contains("Текст сообщения"))
        assertTrue(diag.contains("id="))
        assertTrue(diag.contains("cls=") || diag.contains("vid="))
    }

    @Test
    fun clarificationAndAbortCopy_neverClaimSent_andSkipBlindResend() {
        assertTrue(
            TelegramAdapter.MSG_RECIPIENT_AMBIGUOUS.contains("уточн", ignoreCase = true) ||
                TelegramAdapter.MSG_RECIPIENT_AMBIGUOUS.contains("Уточн"),
        )
        assertTrue(
            TelegramAdapter.MSG_RECIPIENT_AMBIGUOUS.contains(
                "Не сообщай пользователю, что сообщение отправлено",
            ),
        )
        assertFalse(
            TelegramAdapter.MSG_RECIPIENT_AMBIGUOUS.contains(
                TelegramAdapter.FORBIDDEN_FAKE_SUCCESS,
            ),
        )
        assertTrue(
            TelegramAdapter.MSG_RECIPIENT_UNVERIFIED.contains(
                TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY,
            ),
        )
        assertTrue(TelegramAdapter.isRecipientGateFailure(TelegramAdapter.MSG_RECIPIENT_AMBIGUOUS))
        assertTrue(TelegramAdapter.isRecipientGateFailure(TelegramAdapter.MSG_RECIPIENT_UNVERIFIED))
    }

    @Test
    fun telegramUiActionGate_blocksMessageFieldWithoutUniqueRecipient() {
        val bubbleOnly = listOf(
            node(1, text = "Папа", editable = false, top = 40, packageName = TelegramAdapter.TELEGRAM_WEB_PACKAGE),
            node(2, text = "Мама", editable = false, top = 300, packageName = TelegramAdapter.TELEGRAM_WEB_PACKAGE),
            node(
                3,
                text = "Сообщение",
                desc = "Message",
                cls = "EditText",
                editable = true,
                packageName = TelegramAdapter.TELEGRAM_WEB_PACKAGE,
                top = 1800,
            ),
        )
        val decision = TelegramRecipientGate.beforeTypeOrSend(
            nodes = bubbleOnly,
            packageName = TelegramAdapter.TELEGRAM_WEB_PACKAGE,
            expectedChatQueries = listOf("Мама"),
            targetNode = bubbleOnly[2],
            action = TelegramRecipientGate.Action.SET_TEXT,
        )
        assertFalse(decision.allowed)
        assertNotNull(decision.abortMessage)
    }

    @Test
    fun telegramUiActionGate_allowsUniqueRecipientComposer() {
        val nodes = listOf(
            node(
                1,
                text = "Мама",
                editable = false,
                top = 40,
                packageName = TelegramAdapter.TELEGRAM_PACKAGE,
            ),
            node(
                2,
                text = "Сообщение",
                desc = "Message",
                cls = "EditText",
                editable = true,
                packageName = TelegramAdapter.TELEGRAM_PACKAGE,
                top = 1800,
            ),
        )
        val decision = TelegramRecipientGate.beforeTypeOrSend(
            nodes = nodes,
            packageName = TelegramAdapter.TELEGRAM_PACKAGE,
            expectedChatQueries = listOf("Мама"),
            targetNode = nodes[1],
            action = TelegramRecipientGate.Action.SET_TEXT,
        )
        assertTrue(decision.allowed)
    }

    private fun openChat() = listOf(
        node(1, text = "Папа", top = 40, packageName = TelegramAdapter.TELEGRAM_PACKAGE),
        node(2, desc = "Message", editable = true, top = 1800),
        node(3, desc = "Отправить", clickable = true, top = 1800),
    )

    @Test
    fun visibleChatCannotSupplyItsOwnRecipient() {
        val nodes = openChat()
        for (queries in listOf(emptyList(), listOf(" ", "\t"))) {
            for (action in TelegramRecipientGate.Action.entries) {
                val target = if (action == TelegramRecipientGate.Action.SET_TEXT) nodes[1] else nodes[2]
                val result = TelegramRecipientGate.beforeTypeOrSend(
                    nodes, TelegramAdapter.TELEGRAM_PACKAGE, queries, target, action,
                )
                assertFalse("unexpected permission for $action", result.allowed)
                assertEquals(TelegramChatContext.RecipientStatus.MISSING, result.evidence?.status)
                assertFalse(result.abortMessage.orEmpty().contains("Папа"))
            }
        }
    }

    @Test
    fun unknownRecipientCannotUseAlternateSendOrMissingTarget() {
        val nodes = openChat() + node(4, desc = "Send", clickable = true)
        for (target in listOf(nodes.last(), null)) {
            assertFalse(
                TelegramRecipientGate.beforeTypeOrSend(
                    nodes, TelegramAdapter.TELEGRAM_PACKAGE, emptyList(), target,
                    TelegramRecipientGate.Action.CLICK_SEND,
                ).allowed,
            )
        }
    }

    @Test
    fun namesWithCommaAndPartialSavedAliasesAreNotIdentities() {
        val nodes = openChat()
        assertFalse(TelegramChatContext.shouldAttemptSend(
            listOf(nodes.first().copy(text = "Папа, коллега")) + nodes.drop(1), listOf("Папа"),
        ))
        assertEquals(listOf("И"), TelegramSendPlanner.chatSearchQueries("И"))
    }

    @Test
    fun pollBindsLateSendToTheSameSnapshotAsTheHeader() {
        val chat = openChat()
        val queries = listOf("Папа")
        val waiting = TelegramRecipientGate.probeSend(chat.dropLast(1), queries)
        assertNull(waiting.match)
        assertNull(waiting.refusal)
        assertEquals(3, TelegramRecipientGate.probeSend(chat, queries).match?.nodeId)
        val switched = chat.toMutableList().apply { set(0, first().copy(text = "Другой")) }
        val refused = TelegramRecipientGate.probeSend(switched, queries)
        assertNull(refused.match)
        assertNotNull(refused.refusal)
        assertNull(TelegramRecipientGate.probeSend(chat, emptyList()).match)
    }

    @Test
    fun sparseBubbleAndConflictingHeadersDoNotProveIdentity() {
        val chat = openChat()
        val bubble = chat.first().copy(top = 500)
        val sparse = chat.take(2).map { it.copy(top = null) }
        assertFalse(TelegramChatContext.shouldAttemptSend(sparse, listOf("Папа")))
        val peer = chat.first().copy(id = 7, text = "Другой")
        for (nodes in listOf(listOf(bubble) + chat.drop(1), chat + peer)) {
            assertFalse(TelegramChatContext.shouldAttemptSend(nodes, listOf("Папа")))
        }
    }

    @Test
    fun searchAndOtherAppsStayUsableButDraftTextCannotMasqueradeAsSearch() {
        val search = node(7, desc = "Поиск", editable = true)
        val draft = node(8, text = "search", viewId = "message", editable = true)
        fun allowed(target: ScreenDistiller.DistilledNode, pkg: String) =
            TelegramRecipientGate.beforeTypeOrSend(
                listOf(target), pkg, emptyList(), target, TelegramRecipientGate.Action.SET_TEXT,
            ).allowed
        assertTrue(allowed(search, TelegramAdapter.TELEGRAM_PACKAGE))
        assertFalse(allowed(draft.copy(viewId = null, top = 1800), TelegramAdapter.TELEGRAM_PACKAGE))
        assertTrue(allowed(draft, "com.example.notes"))
        assertFalse(allowed(draft, TelegramAdapter.TELEGRAM_WEB_PACKAGE))
    }

    @Test
    fun knownChatAllowsSendButSwitchOrForeignSnapshotBlocksIt() {
        val nodes = openChat()
        fun allowed(query: String, pkg: String) = TelegramRecipientGate.beforeTypeOrSend(
            nodes, pkg, listOf(query), nodes.last(), TelegramRecipientGate.Action.CLICK_SEND,
        ).allowed
        assertTrue(allowed("Папа", TelegramAdapter.TELEGRAM_PACKAGE))
        assertFalse(allowed("Мама", TelegramAdapter.TELEGRAM_PACKAGE))
        assertFalse(allowed("Папа", "com.example.notes"))
    }

    private fun node(
        id: Int,
        text: String? = null,
        desc: String? = null,
        cls: String? = null,
        viewId: String? = null,
        clickable: Boolean = false,
        editable: Boolean = false,
        packageName: String? = null,
        left: Int? = null,
        top: Int? = null,
        right: Int? = null,
        bottom: Int? = null,
        row: String? = null,
    ) = ScreenDistiller.DistilledNode(
        id = id,
        text = text,
        desc = desc,
        cls = cls,
        viewId = viewId,
        clickable = clickable,
        editable = editable,
        packageName = packageName,
        left = left,
        top = top,
        right = right,
        bottom = bottom,
        row = row,
    )
}
