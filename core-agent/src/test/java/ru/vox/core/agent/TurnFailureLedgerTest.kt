package ru.vox.core.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.llm.ChatMessage
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmRequest
import ru.vox.core.llm.LlmResponse
import ru.vox.core.llm.LlmResult
import ru.vox.core.llm.ToolCall
import ru.vox.core.llm.ToolFunctionCall

/**
 * Unresolved tool failures must survive later passive reads / progress / unrelated
 * successes. Only a same-action retry or a verified recovery of the same goal clears.
 */
class TurnFailureLedgerTest {

    @Test
    fun errorThenReadScreen_isFailed() = runBlocking {
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                sendTelegram = { _, _ -> ToolResult.Err("send failed") },
                readScreen = { ToolResult.Ok("""[{"id":1}]""") },
            ),
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
            toolCalls(BuiltinTools.READ_SCREEN, "{}"),
            text("Готово, отправил."),
        )
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
        assertFalse(result.outcome.allowsRecipePersist)
    }

    @Test
    fun errorThenUpdateProgress_isFailed() = runBlocking {
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                sendTelegram = { _, _ -> ToolResult.Err("send failed") },
            ),
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
            toolCalls(
                BuiltinTools.UPDATE_PROGRESS,
                """{"goal":"send","completion_criteria":"sent"}""",
            ),
            text("Готово."),
        )
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
    }

    @Test
    fun sameBatch_errorThenSuccess_isFailed() = runBlocking {
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                sendTelegram = { _, _ -> ToolResult.Err("send failed") },
                readScreen = { ToolResult.Ok("""[{"id":1}]""") },
            ),
            dualCalls(
                BuiltinTools.SEND_TELEGRAM_MESSAGE to """{"chat":"мама","text":"привет"}""",
                BuiltinTools.READ_SCREEN to "{}",
            ),
            text("Готово."),
        )
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
    }

    @Test
    fun sameBatch_successThenError_isFailed() = runBlocking {
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                sendTelegram = { _, _ -> ToolResult.Err("send failed") },
                readScreen = { ToolResult.Ok("""[{"id":1}]""") },
            ),
            dualCalls(
                BuiltinTools.READ_SCREEN to "{}",
                BuiltinTools.SEND_TELEGRAM_MESSAGE to """{"chat":"мама","text":"привет"}""",
            ),
            text("Не получилось."),
        )
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
    }

    @Test
    fun errorThenUnrelatedSuccess_isFailed() = runBlocking {
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                sendTelegram = { _, _ -> ToolResult.Err("send failed") },
                getWeather = { ToolResult.Ok("Погода: ясно") },
            ),
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
            toolCalls(BuiltinTools.GET_WEATHER, """{"city":"Москва"}"""),
            text("Погода ясная."),
        )
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
    }

    @Test
    fun errorThenSuccessfulRetry_isCompleted() = runBlocking {
        var attempts = 0
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                sendTelegram = { _, _ ->
                    attempts++
                    if (attempts == 1) ToolResult.Err("send failed")
                    else ToolResult.Ok("Сообщение доставлено в чат мама.")
                },
            ),
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
            text("Отправил маме."),
        )
        assertEquals(2, attempts)
        assertEquals(AgentTurnOutcome.Completed, result.outcome)
        assertTrue(result.outcome.allowsRecipePersist)
    }

    @Test
    fun uiActionMissThenSameTargetRecovery_isCompleted() = runBlocking {
        var clicks = 0
        val screenA = """[{"id":3,"text":"Отправить","clickable":true}]"""
        val screenB = """[{"id":7,"text":"Отправить","clickable":true}]"""
        var reads = 0
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                readScreen = {
                    reads++
                    if (reads == 1) ToolResult.Ok(screenA) else ToolResult.Ok(screenB)
                },
                uiAction = {
                    clicks++
                    if (clicks == 1) ToolResult.Err("node 3 not found")
                    else ToolResult.Ok("clicked Отправить")
                },
            ),
            toolCalls(BuiltinTools.READ_SCREEN, "{}"),
            toolCalls(BuiltinTools.UI_ACTION, """{"action":"click","node":3}"""),
            toolCalls(BuiltinTools.READ_SCREEN, "{}"),
            toolCalls(BuiltinTools.UI_ACTION, """{"action":"click","node":7}"""),
            text("Нажал Отправить."),
        )
        assertEquals(2, clicks)
        assertEquals(AgentTurnOutcome.Completed, result.outcome)
    }

    @Test
    fun uiActionNodeIdsResolveToStableLabel() {
        val screen = """[{"id":3,"text":"Отправить","viewId":"send_btn"}]"""
        val a = TurnFailureLedger.actionKey(
            BuiltinTools.UI_ACTION,
            """{"action":"click","node":3}""",
            screenJson = screen,
        )
        val b = TurnFailureLedger.actionKey(
            BuiltinTools.UI_ACTION,
            """{"action":"click","node":7}""",
            screenJson = """[{"id":7,"text":"Отправить","viewId":"send_btn"}]""",
        )
        assertEquals(a, b)
        assertTrue(a.contains("отправить"))
        assertFalse(a.contains("|n=3"))
    }

    @Test
    fun twoRecipients_firstFailsSecondSucceeds_isFailed() = runBlocking {
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                sendTelegram = { chat, _ ->
                    if (chat.equals("мама", ignoreCase = true)) ToolResult.Err("send failed")
                    else ToolResult.Ok("Сообщение доставлено в чат папа.")
                },
            ),
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"папа","text":"привет"}"""),
            text("Отправил папе."),
        )
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
        assertFalse(result.outcome.allowsRecipePersist)
    }

    @Test
    fun sameRecipient_retriedWithRephrasedArgs_isCompleted() = runBlocking {
        var attempts = 0
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                sendTelegram = { _, _ ->
                    attempts++
                    if (attempts == 1) ToolResult.Err("send failed")
                    else ToolResult.Ok("Сообщение доставлено в чат мама.")
                },
            ),
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"Мама","text":"Привет!"}"""),
            text("Отправил маме."),
        )
        assertEquals(2, attempts)
        assertEquals(AgentTurnOutcome.Completed, result.outcome)
    }

    @Test
    fun failedSendTapThenUnrelatedTap_isFailed() = runBlocking {
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                uiAction = { args ->
                    when {
                        args.contains("Отправить") -> ToolResult.Err("Send not found")
                        else -> ToolResult.Ok("clicked Назад")
                    }
                },
            ),
            toolCalls(
                BuiltinTools.UI_ACTION,
                """{"action":"click","text_contains":"Отправить"}""",
            ),
            toolCalls(
                BuiltinTools.UI_ACTION,
                """{"action":"click","text_contains":"Назад"}""",
            ),
            text("Нажал Назад."),
        )
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
    }

    @Test
    fun failedSendTapThenReadScreen_isFailed() = runBlocking {
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                uiAction = { ToolResult.Err("Send not found") },
                readScreen = { ToolResult.Ok("""[{"id":1,"text":"ok"}]""") },
            ),
            toolCalls(
                BuiltinTools.UI_ACTION,
                """{"action":"click","text_contains":"Отправить"}""",
            ),
            toolCalls(BuiltinTools.READ_SCREEN, "{}"),
            text("На экране всё видно."),
        )
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
    }

    @Test
    fun failedSendTapThenOpenApp_isFailed() = runBlocking {
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                uiAction = { ToolResult.Err("Send not found") },
                openApp = { ToolResult.Ok("opened") },
            ),
            toolCalls(
                BuiltinTools.UI_ACTION,
                """{"action":"click","text_contains":"Отправить"}""",
            ),
            toolCalls(BuiltinTools.OPEN_APP, """{"package":"org.telegram.messenger"}"""),
            text("Открыл Telegram."),
        )
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
    }

    @Test
    fun failedSendTapThenGetCurrentTime_isFailed() = runBlocking {
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                uiAction = { ToolResult.Err("Send not found") },
                getCurrentTime = { ToolResult.Ok("Сейчас 12:00") },
            ),
            toolCalls(
                BuiltinTools.UI_ACTION,
                """{"action":"click","text_contains":"Отправить"}""",
            ),
            toolCalls(BuiltinTools.GET_CURRENT_TIME, "{}"),
            text("Сейчас полдень."),
        )
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
    }

    @Test
    fun failedSendTapThenSetVolume_isFailed() = runBlocking {
        val setVolume = AgentTool(
            name = SystemApiTools.SET_VOLUME,
            description = "vol",
            sensitivity = ToolSensitivity.SAFE,
            parameters = kotlinx.serialization.json.buildJsonObject {
                put("type", kotlinx.serialization.json.JsonPrimitive("object"))
            },
            execute = { _, _ -> ToolResult.Ok("volume set") },
        )
        val registry = ToolRegistry(BuiltinTools.defaultRegistry(
            uiAction = { ToolResult.Err("Send not found") },
        ).all() + setVolume)
        val result = AgentOrchestrator(
            ScriptedLlm(
                toolCalls(
                    BuiltinTools.UI_ACTION,
                    """{"action":"click","text_contains":"Отправить"}""",
                ),
                toolCalls(
                    SystemApiTools.SET_VOLUME,
                    """{"stream":"media","level_percent":50}""",
                ),
                text("Громкость 50."),
            ),
            registry,
        ).handleUserText("отправь и громкость")
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
    }

    @Test
    fun twoGoals_missInFirst_secondGoalSuccess_isFailed() = runBlocking {
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                sendTelegram = { chat, _ ->
                    if (chat.equals("мама", ignoreCase = true)) {
                        ToolResult.Ok(
                            "Открыт Telegram — продолжаю через экран. Не удалось отправить автоматически.",
                        )
                    } else {
                        ToolResult.Ok(
                            "Текст убран из поля ввода после Отправить — похоже, сообщение ушло.",
                        )
                    }
                },
                uiAction = { ToolResult.Err("Send not found") },
            ),
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
            toolCalls(
                BuiltinTools.UI_ACTION,
                """{"action":"click","text_contains":"Отправить"}""",
            ),
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"папа","text":"привет"}"""),
            text("Отправил папе."),
        )
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
    }

    @Test
    fun goalAchievedIdentityArgs_handlesQuotesAndSwappedChat() {
        val quoted = TurnFailureLedger.telegramIdentityArgsJson("""мама "дома"""")
        val parsed = kotlinx.serialization.json.Json.parseToJsonElement(quoted)
        assertTrue(parsed is kotlinx.serialization.json.JsonObject)
        val chatVal = (parsed as kotlinx.serialization.json.JsonObject)["chat"]
            ?.let { (it as kotlinx.serialization.json.JsonPrimitive).content }
        assertTrue(chatVal!!.contains("мама"))
        assertTrue(chatVal.contains("дома") || chatVal.contains('"'))

        val swappedArgs = """{"chat":"привет как дела сегодня вечером?","text":"Мама"}"""
        val keyFromSwapped = TurnFailureLedger.actionKey(
            BuiltinTools.SEND_TELEGRAM_MESSAGE,
            swappedArgs,
        )
        val keyFromAchieved = TurnFailureLedger.actionKey(
            BuiltinTools.SEND_TELEGRAM_MESSAGE,
            TurnFailureLedger.telegramIdentityArgsJson("Мама"),
        )
        assertEquals(keyFromSwapped, keyFromAchieved)
        assertTrue(keyFromSwapped.contains("мама"))
    }

    @Test
    fun readScreenErrorThenSuccess_isCompleted() = runBlocking {
        var reads = 0
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                readScreen = {
                    reads++
                    if (reads == 1) ToolResult.Err("screen unavailable")
                    else ToolResult.Ok("""[{"id":1,"text":"ok"}]""")
                },
            ),
            toolCalls(BuiltinTools.READ_SCREEN, "{}"),
            toolCalls(BuiltinTools.READ_SCREEN, "{}"),
            text("На экране всё видно."),
        )
        assertEquals(2, reads)
        assertEquals(AgentTurnOutcome.Completed, result.outcome)
    }

    @Test
    fun waitForTimeoutThenGoalVerified_isCompleted() = runBlocking {
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                waitFor = { ToolResult.Err("timeout waiting for Send") },
                sendTelegram = { _, _ ->
                    ToolResult.Ok(
                        "Текст убран из поля ввода после Отправить — похоже, сообщение ушло.",
                    )
                },
            ),
            toolCalls(
                BuiltinTools.WAIT_FOR,
                """{"text_contains":"Отправить","timeout_ms":1000}""",
            ),
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
            text("Отправил маме."),
        )
        assertEquals(AgentTurnOutcome.Completed, result.outcome)
    }

    @Test
    fun weatherErrorWithNoLaterSuccess_isFailed() = runBlocking {
        val result = AgentOrchestrator(
            ScriptedLlm(
                toolCalls(BuiltinTools.GET_WEATHER, """{"city":"Москва"}"""),
                text("Не смог узнать погоду."),
            ),
            BuiltinTools.defaultRegistry(
                getWeather = { ToolResult.Err("сеть недоступна") },
            ),
        ).handleUserText("какая погода в Москве")
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
    }

    @Test
    fun telegramHandoffThenUiActionWithoutEvidence_isFailed() = runBlocking {
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                sendTelegram = { _, _ ->
                    ToolResult.Ok(
                        "Открыт Telegram — продолжаю через экран. Не удалось отправить автоматически.",
                    )
                },
                uiAction = { ToolResult.Ok("clicked Отправить") },
            ),
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
            toolCalls(
                BuiltinTools.UI_ACTION,
                """{"action":"click","text_contains":"Отправить"}""",
            ),
            text("Отправил."),
        )
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
        assertFalse(result.outcome.marksPlanCompleted)
    }

    @Test
    fun telegramHandoffThenGoalAchievedViaUi_isCompleted_withoutSecondSend() = runBlocking {
        var attempts = 0
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                sendTelegram = { _, _ ->
                    attempts++
                    ToolResult.Ok(
                        "Открыт Telegram — продолжаю через экран. Не удалось отправить автоматически.",
                    )
                },
                uiAction = { args ->
                    when {
                        args.contains("set_text") -> ToolResult.Ok("typed")
                        else -> ToolResult.GoalAchieved(
                            identityTool = BuiltinTools.SEND_TELEGRAM_MESSAGE,
                            identityArgsJson = """{"chat":"мама"}""",
                            summary = "Сообщение отправлено маме: подтверждено на экране.",
                        )
                    }
                },
            ),
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
            toolCalls(BuiltinTools.UI_ACTION, """{"action":"set_text","text":"привет"}"""),
            toolCalls(
                BuiltinTools.UI_ACTION,
                """{"action":"click","text_contains":"Отправить"}""",
            ),
            text("Отправил маме."),
        )
        assertEquals(1, attempts)
        assertEquals(AgentTurnOutcome.Completed, result.outcome)
        assertTrue(result.outcome.marksPlanCompleted)
    }

    @Test
    fun uiMissThenGoalAchieved_settlesMissWithoutUnrelatedTap() = runBlocking {
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                sendTelegram = { _, _ ->
                    ToolResult.Ok(
                        "Открыт Telegram — продолжаю через экран. Не удалось отправить автоматически.",
                    )
                },
                uiAction = { args ->
                    when {
                        args.contains("Отправить") && args.contains("\"node\":3") ->
                            ToolResult.Err("node 3 not found")
                        args.contains("Отправить") -> ToolResult.GoalAchieved(
                            identityTool = BuiltinTools.SEND_TELEGRAM_MESSAGE,
                            identityArgsJson = """{"chat":"мама"}""",
                            summary = "Сообщение отправлено маме: подтверждено на экране.",
                        )
                        else -> ToolResult.Ok("clicked Назад")
                    }
                },
            ),
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
            toolCalls(
                BuiltinTools.UI_ACTION,
                """{"action":"click","node":3,"text_contains":"Отправить"}""",
            ),
            toolCalls(
                BuiltinTools.UI_ACTION,
                """{"action":"click","text_contains":"Отправить"}""",
            ),
            text("Отправил."),
        )
        assertEquals(AgentTurnOutcome.Completed, result.outcome)
    }

    @Test
    fun twoSmsRecipients_firstFailsSecondSucceeds_isFailed() = runBlocking {
        val registry = SystemApiTools.mergeRegistry(
            BuiltinTools.defaultRegistry(),
            SystemApiTools.tools(
                sendSms = { phone, _ ->
                    if (phone.contains("мама", ignoreCase = true)) ToolResult.Err("sms failed")
                    else ToolResult.Ok("sms sent")
                },
            ),
        )
        val result = AgentOrchestrator(
            ScriptedLlm(
                toolCalls(SystemApiTools.SEND_SMS, """{"phone_number":"мама","text":"привет"}"""),
                toolCalls(SystemApiTools.SEND_SMS, """{"phone_number":"папа","text":"привет"}"""),
                text("Отправил папе."),
            ),
            registry,
        ).handleUserText("отправь смс")
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
        val momKey = TurnFailureLedger.actionKey(
            SystemApiTools.SEND_SMS,
            """{"phone_number":"мама","text":"привет"}""",
        )
        val dadKey = TurnFailureLedger.actionKey(
            SystemApiTools.SEND_SMS,
            """{"phone_number":"папа","text":"привет"}""",
        )
        assertTrue(momKey != dadKey)
        assertTrue(momKey.contains("мама"))
    }

    @Test
    fun unconfirmedTelegramSendThenReadScreen_isFailed() = runBlocking {
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                sendTelegram = { _, _ ->
                    ToolResult.Ok("Отправка не подтверждена в ленте чата.")
                },
                readScreen = { ToolResult.Ok("""[{"id":1}]""") },
            ),
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
            toolCalls(BuiltinTools.READ_SCREEN, "{}"),
            text("Сообщение отправлено."),
        )
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
        assertFalse(result.outcome.marksPlanCompleted)
    }

    @Test
    fun unknownToolThenReadScreen_isFailed() = runBlocking {
        val result = run(
            registry = BuiltinTools.defaultRegistry(
                readScreen = { ToolResult.Ok("[]") },
            ),
            toolCalls("not_a_real_tool", "{}"),
            toolCalls(BuiltinTools.READ_SCREEN, "{}"),
            text("Готово."),
        )
        assertEquals(AgentTurnOutcome.Failed, result.outcome)
    }

    @Test
    fun unresolvedSend_survivesBudgetContinuation() = runBlocking {
        val registry = BuiltinTools.defaultRegistry(
            sendTelegram = { _, _ -> ToolResult.Err("send failed") },
            readScreen = { ToolResult.Ok("[]") },
            openApp = { ToolResult.Ok("opened") },
        )
        val llm = ScriptedLlm(
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
            toolCalls(BuiltinTools.READ_SCREEN, "{}"),
            toolCalls(BuiltinTools.OPEN_APP, """{"package":"x"}"""),
            text("Всё сделано."),
        )
        val orch = AgentOrchestrator(llm, registry, maxReactSteps = 2, stepBudgetChunk = 2)
        val history = mutableListOf<ChatMessage>()
        val first = orch.handleUserText("напиши маме в телеграм привет", history = history)
        assertEquals(AgentTurnOutcome.Exhausted, first.outcome)
        val second = orch.handleUserText("продолжай", history = history)
        assertEquals(AgentTurnOutcome.Failed, second.outcome)
        assertFalse(second.outcome.allowsRecipePersist)
    }

    @Test
    fun deniedThenReadScreen_isFailed() = runBlocking {
        val ledger = TurnFailureLedger()
        ledger.recordDenied(BuiltinTools.FORGET_FACT, """{"query":"жена"}""")
        ledger.record(BuiltinTools.READ_SCREEN, ToolResult.Ok("[]"), "{}")
        assertTrue(ledger.hasUnresolved())
        assertTrue(ledger.snapshot().keys.any { it.startsWith("action:forget_fact") })
    }

    @Test
    fun sendFailThenConfirmedUnrelatedSuccess_isFailed() = runBlocking {
        val registry = BuiltinTools.defaultRegistry(
            sendTelegram = { _, _ -> ToolResult.Err("send failed") },
            forgetFact = { query -> ToolResult.Ok("forgot:$query") },
        )
        val llm = ScriptedLlm(
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
            toolCalls(BuiltinTools.FORGET_FACT, """{"query":"жена"}"""),
        )
        val orch = AgentOrchestrator(llm, registry)
        val pending = orch.handleUserText("напиши маме и забудь факт про жену")
        assertTrue(pending.awaitingConfirmation)
        val confirmed = orch.handleUserText("подтверждаю")
        assertEquals(AgentTurnOutcome.Failed, confirmed.outcome)
        assertFalse(confirmed.outcome.allowsRecipePersist)
    }

    @Test
    fun telegramOnlyMissingRecipient_isNeedsInput() = runBlocking {
        val llm = ScriptedLlm(text("Кому написать?"))
        val result = AgentOrchestrator(llm, BuiltinTools.defaultRegistry())
            .handleUserText("напиши в телеграм")
        assertEquals(AgentTurnOutcome.NeedsInput, result.outcome)
        assertFalse(result.awaitingConfirmation)
        assertTrue(result.awaitingClarification)
    }

    @Test
    fun clarifyingQuestion_isNeedsInput_notConfirmation() = runBlocking {
        val llm = ScriptedLlm(text("Кому написать?"))
        val result = AgentOrchestrator(llm, BuiltinTools.defaultRegistry())
            .handleUserText("напиши сообщение")
        assertEquals(AgentTurnOutcome.NeedsInput, result.outcome)
        assertFalse(result.awaitingConfirmation)
        assertTrue(result.awaitingClarification)
        assertFalse(result.outcome.marksPlanCompleted)
        assertFalse(result.outcome.reportsAsFailure)
    }

    @Test
    fun politeQuestionAfterChat_stillCompleted() = runBlocking {
        val llm = ScriptedLlm(text("Привет! Чем помочь?"))
        val result = AgentOrchestrator(llm, BuiltinTools.defaultRegistry())
            .handleUserText("привет")
        assertEquals(AgentTurnOutcome.Completed, result.outcome)
        assertFalse(result.awaitingClarification)
        assertFalse(result.awaitingConfirmation)
    }

    @Test
    fun ambiguousTelegramRecipient_isNeedsInput() = runBlocking {
        val registry = BuiltinTools.defaultRegistry(
            sendTelegram = { _, _ ->
                ToolResult.NeedsClarification(
                    "Несколько чатов подходят. Уточни у пользователя, какой именно чат.",
                )
            },
        )
        val result = run(
            registry = registry,
            toolCalls(BuiltinTools.SEND_TELEGRAM_MESSAGE, """{"chat":"мама","text":"привет"}"""),
        )
        assertEquals(AgentTurnOutcome.NeedsInput, result.outcome)
        assertFalse(result.awaitingConfirmation)
        assertTrue(result.awaitingClarification)
        assertFalse(result.outcome.marksPlanCompleted)
    }

    @Test
    fun tapRetryWithEquivalentSelectorClearsOnlyThatButton() {
        val ledger = TurnFailureLedger()
        ledger.record(BuiltinTools.UI_ACTION, ToolResult.Err("miss"), """{"action":"tap","text":"Готово"}""")
        ledger.record(BuiltinTools.UI_ACTION, ToolResult.Ok("ok"), """{"action":"click","text":"Назад"}""")
        assertTrue(ledger.hasUnresolved())
        ledger.record(
            BuiltinTools.UI_ACTION, ToolResult.Ok("ok"),
            """{"action":"tap_node","node":7,"selector":{"contentDesc":"готово"}}""",
        )
        assertFalse(ledger.hasUnresolved())
    }

    @Test
    fun unrelatedTaskAndNoteSuccessCannotEraseFailure() {
        for ((tool, field) in listOf(
            VoxTasksTools.UPDATE to "task_id_or_title",
            VoxNotesTools.EDIT to "note_id_or_title",
        )) {
            val ledger = TurnFailureLedger()
            val args = """{"$field":"first"}"""
            ledger.record(tool, ToolResult.Err("failed"), args)
            ledger.record(tool, ToolResult.Ok("ok"), """{"$field":"second"}""")
            assertTrue(tool, ledger.hasUnresolved())
            ledger.record(tool, ToolResult.Ok("ok"), args)
            assertFalse(tool, ledger.hasUnresolved())
        }
    }

    @Test
    fun openingChatDoesNotVerifyEarlierHandoff() {
        val ledger = TurnFailureLedger()
        val args = """{"chat":"мама","text":"привет"}"""
        ledger.record(BuiltinTools.SEND_TELEGRAM_MESSAGE, ToolResult.Err("Продолжи через экран"), args)
        ledger.record(BuiltinTools.SEND_TELEGRAM_MESSAGE, ToolResult.Ok("Открыл чат"), args)
        assertTrue(ledger.hasUnresolved())
    }

    private suspend fun run(
        registry: ToolRegistry,
        vararg script: LlmResult,
    ) = AgentOrchestrator(ScriptedLlm(*script), registry)
        .handleUserText("напиши сообщение маме")

    private fun toolCalls(name: String, args: String): LlmResult =
        LlmResult.Success(
            LlmResponse(
                message = ChatMessage(
                    role = "assistant",
                    toolCalls = listOf(
                        ToolCall(
                            id = name,
                            function = ToolFunctionCall(name = name, arguments = args),
                        ),
                    ),
                ),
            ),
        )

    private fun dualCalls(
        first: Pair<String, String>,
        second: Pair<String, String>,
    ): LlmResult =
        LlmResult.Success(
            LlmResponse(
                message = ChatMessage(
                    role = "assistant",
                    toolCalls = listOf(
                        ToolCall(
                            id = "1",
                            function = ToolFunctionCall(name = first.first, arguments = first.second),
                        ),
                        ToolCall(
                            id = "2",
                            function = ToolFunctionCall(name = second.first, arguments = second.second),
                        ),
                    ),
                ),
            ),
        )

    private fun text(content: String): LlmResult =
        LlmResult.Success(LlmResponse(message = ChatMessage(role = "assistant", content = content)))

    private class ScriptedLlm(
        private vararg val results: LlmResult,
    ) : LlmProvider {
        override val id: String = "scripted"
        private var index = 0
        override suspend fun complete(request: LlmRequest): LlmResult {
            val i = index
            index++
            return results.getOrElse(i) { results.last() }
        }
    }
}
