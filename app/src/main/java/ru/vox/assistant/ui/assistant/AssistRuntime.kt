package ru.vox.assistant.ui.assistant

import android.content.Context
import android.content.Intent
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import ru.vox.assistant.VoxApp
import ru.vox.assistant.appfunctions.AppFunctionsAgentSupport
import ru.vox.assistant.data.ChatMemoryStore
import ru.vox.assistant.data.LlmFactory
import ru.vox.assistant.data.defaultapps.DefaultAppCategory
import ru.vox.assistant.data.models.SttEngineResolver
import ru.vox.assistant.data.models.TinyAsrModelPack
import ru.vox.assistant.data.notes.VoxNotesAgentBridge
import ru.vox.assistant.data.systemapi.SystemApiKind
import ru.vox.assistant.data.systemapi.SystemApiToolGate
import ru.vox.assistant.data.tasks.VoxTasksAgentBridge
import ru.vox.assistant.device.AppLauncher
import ru.vox.assistant.device.CalendarRepository
import ru.vox.assistant.device.CallLogRepository
import ru.vox.assistant.device.ContactCaller
import ru.vox.assistant.device.ContactsRepository
import ru.vox.assistant.device.InstalledAppsCatalog
import ru.vox.assistant.device.MediaVolumeController
import ru.vox.assistant.device.NavigationToolSupport
import ru.vox.assistant.device.NotesCreator
import ru.vox.assistant.device.ScreenSnapshotWaiter
import ru.vox.assistant.device.SmsRepository
import ru.vox.assistant.device.TelegramCaller
import ru.vox.assistant.device.WeatherProvider
import ru.vox.assistant.i18n.VoxLocale
import ru.vox.assistant.mcp.McpToolBridge
import ru.vox.assistant.mcp.McpToolExecutor
import ru.vox.core.agent.ActionStepSpeechFormatter
import ru.vox.core.agent.AgentLocale
import ru.vox.core.agent.AgentOrchestrator
import ru.vox.core.agent.AppFunctionsTools
import ru.vox.core.agent.BuiltinTools
import ru.vox.core.agent.SystemApiTools
import ru.vox.core.agent.ToolResult
import ru.vox.core.agent.TurnFailureLedger
import ru.vox.core.agent.VisionFallbackGate
import ru.vox.core.agent.VoxNotesTools
import ru.vox.core.agent.VoxTasksTools
import ru.vox.core.audio.SttEngine
import ru.vox.core.audio.SwitchingSttEngine
import ru.vox.core.audio.tinyasr.TinyAsrSttEngine
import ru.vox.core.debug.VoxDebugLog
import ru.vox.core.llm.ChatMessage
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.VisionLlmClient
import ru.vox.feature.a11y.AlarmGoalTurnGate
import ru.vox.feature.a11y.AlarmGoalVerifier
import ru.vox.feature.a11y.AlarmSessionContext
import ru.vox.feature.a11y.ClickOcclusionPolicy
import ru.vox.feature.a11y.ClickTargetLabelPolicy
import ru.vox.feature.a11y.DeliveryOutcome
import ru.vox.feature.a11y.PostActionScreenPayload
import ru.vox.feature.a11y.ScreenDistiller
import ru.vox.feature.a11y.ScreenSettleMode
import ru.vox.feature.a11y.ScrollTargetPolicy
import ru.vox.feature.a11y.ScrollUntilTextPolicy
import ru.vox.feature.a11y.TelegramAdapter
import ru.vox.feature.a11y.TelegramRecipientGate
import ru.vox.feature.a11y.TelegramSendClickPolicy
import ru.vox.feature.a11y.TelegramSendPlanner
import ru.vox.feature.a11y.ToggleFlapGuard
import ru.vox.feature.a11y.ToggleSetPolicy
import ru.vox.feature.a11y.UiActionArgsParser
import ru.vox.feature.a11y.UiNodeSelector
import ru.vox.feature.a11y.UiNodeSelectorMatcher
import ru.vox.feature.a11y.VoxAccessibilityService
import ru.vox.feature.a11y.WaitForPolicy
import ru.vox.feature.a11y.vision.SecureScreenshotCapturer

/**
 * Runtime bridge so the assistant overlay (and voice-interaction entry points)
 * can build STT / LLM / agent without hard-wiring UI to every module graph edge.
 */
class AssistRuntime(generation: Long = 0) {
    val resources = SessionResources(generation)
    internal val presentation = AssistantPresentation()

    internal fun dismissAssistant() {
        agentSession?.cancelActive()
    }

    internal fun close() {
        resources.close()
        agentSession?.destroy()
        host = null
        agentSession = null
        actionTransparency = null
        actionRecipeRecorder = null
        resumeGuardAllowAsk = false
    }

    @Volatile
    var host: Host? = null

    @Volatile
    var agentSession: AgentSessionController? = null

    @Volatile
    var actionTransparency: ActionTransparencyCoordinator? = null

    /**
     * When true, [TelegramResumeSendGuard.evaluateScreenCheck] may return AskUser
     * for ambiguous / untied screens. Set only while resuming a Plan row that
     * restored unconfirmed sends — never during unrelated navigation.
     */
    @Volatile
    var resumeGuardAllowAsk: Boolean = false

    /** Per-task anti-flap guard for alarm/list switches. */
    val toggleFlapGuard: ToggleFlapGuard = ToggleFlapGuard()

    /** Alarm set by the previous task (for «отмени этот»). */
    val alarmContext: AlarmSessionContext = AlarmSessionContext()

    @Volatile
    var actionRecipeRecorder: ru.vox.assistant.data.actionmemory.ActionRecipeRecorder? = null

    /** Per-turn only. Replay, a new turn and a cancelled runner cannot share a recipient. */
    internal class TelegramTurn : AbstractCoroutineContextElement(Key) {
        companion object Key : CoroutineContext.Key<TelegramTurn>

        val receipts = TelegramResumeSendGuard.TurnReceipts()
        var queries: List<String> = emptyList()

        /** Handoff identity for structured [ToolResult.GoalAchieved] after UI Send. */
        var pendingChat: String? = null
        var pendingText: String? = null
        var beforeMessageCount: Int = 0
        var sendStartedAt: java.time.Instant? = null

        fun clearPendingHandoff() {
            queries = emptyList()
            pendingChat = null
            pendingText = null
            beforeMessageCount = 0
            sendStartedAt = null
        }
    }

    interface Host {
        fun createStt(context: Context): SttEngine
        fun createLlm(context: Context): LlmProvider
        fun createOrchestrator(context: Context): AgentOrchestrator
        fun currentScreenJson(): String?
        fun chatMemory(): ChatMemoryStore
        fun seedHistory(): MutableList<ChatMessage>
        suspend fun recordTurn(
            role: String,
            text: String,
            toolSummary: String? = null,
            toolsUsed: List<String> = emptyList(),
        )
    }

    val overlayActivityClass = "ru.vox.assistant.ui.assistant.AssistantOverlayActivity"

    fun overlayIntent(context: Context): Intent =
        Intent().setClassName(context.packageName, overlayActivityClass).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP,
            )
            putExtra(AssistantOverlayActivity.EXTRA_FROM_ASSIST, true)
            putExtra(
                AssistantOverlayActivity.EXTRA_INVOCATION_ID,
                android.os.SystemClock.elapsedRealtimeNanos(),
            )
        }
}

/** Everything that determines which STT engine a listen request uses. */
private data class SttChoice(
    val modelId: String,
    val languageTag: String,
    val preferredService: String?,
)

class DefaultAssistRuntimeHost(
    private val app: VoxApp,
    private val runtime: AssistRuntime = app.runtime,
) : AssistRuntime.Host {

    override fun createStt(context: Context): SttEngine {
        val appContext = context.applicationContext
        fun system(choice: SttChoice): SttEngine = app.bindings.speech.create(
            choice.preferredService,
            choice.languageTag,
        )
        fun choice() = SttChoice(
            modelId = SttEngineResolver.resolveActiveSttModelId(
                app.modelPreferences,
                app.modelStorage,
            ),
            languageTag = VoxLocale.sttLanguageTag(app),
            preferredService = app.modelPreferences.preferredRecognitionService.takeIf {
                it.isNotBlank()
            },
        )
        val engine = SwitchingSttEngine(
            select = ::choice,
            create = { selected, fallBack ->
                if (selected.modelId == TinyAsrModelPack.MODEL_ID) {
                    TinyAsrSttEngine(
                        context = appContext,
                        files = TinyAsrModelPack.modelFiles(app.modelStorage),
                        languageTag = selected.languageTag,
                        onModelUnavailable = fallBack,
                    )
                } else {
                    system(selected)
                }
            },
            createFallback = { system(choice()) },
            fallbackScope = CoroutineScope(
                app.applicationScope.coroutineContext + Dispatchers.Main.immediate,
            ),
        )
        return runtime.resources.own(engine)
    }

    override fun createLlm(context: Context): LlmProvider {
        val config = app.settingsStore.loadConfig()
        return LlmFactory.create(context.applicationContext, config)
    }

    override fun chatMemory(): ChatMemoryStore = app.chatMemoryStore

    override fun seedHistory(): MutableList<ChatMessage> =
        chatMemory().recentMessagesForLlm(ChatMemoryStore.DEFAULT_CONTEXT_WINDOW).toMutableList()

    override suspend fun recordTurn(
        role: String,
        text: String,
        toolSummary: String?,
        toolsUsed: List<String>,
    ) {
        if (text.isBlank()) return
        chatMemory().appendTurn(
            role = role,
            text = text,
            toolSummary = toolSummary,
            toolsUsed = toolsUsed,
        )
    }

    override fun createOrchestrator(context: Context): AgentOrchestrator {
        val appContext = context.applicationContext
        val llm = createLlm(appContext)
        val telegram = TelegramAdapter(appContext)
        val weather = WeatherProvider(appContext)
        val memory = chatMemory()
        val registry = BuiltinTools.defaultRegistry(
            openApp = { pkg ->
                val query = pkg.trim()
                val preLabel = ru.vox.assistant.data.actionmemory.AppPackageVersions
                    .appLabel(appContext, query)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                val spokenName = preLabel
                    ?: query.takeUnless { it.contains('.') && !it.contains(' ') }
                    ?: "приложение"
                val agentLocale = ru.vox.assistant.i18n.VoxLocale.agentLocale(app)
                runtime.actionTransparency?.noteToolStep(
                    toolName = BuiltinTools.OPEN_APP,
                    argsJson = """{"package":"$query","display":"${preLabel ?: spokenName}"}""",
                    spokenOverride = ActionStepSpeechFormatter.openApp(spokenName, agentLocale),
                )
                val tracker = runtime.actionTransparency?.tracker
                val service = VoxAccessibilityService.instance
                val before = NavigationToolSupport.capture(service)
                val result = AppLauncher.open(appContext, query)
                val resolvedPkg = result.packageName?.trim().orEmpty().ifBlank { query }
                val label = ru.vox.assistant.data.actionmemory.AppPackageVersions
                    .appLabel(appContext, resolvedPkg)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: preLabel
                if (
                    result.ok &&
                    !label.isNullOrBlank() &&
                    !label.equals(spokenName, ignoreCase = true)
                ) {
                    // Chip only — TTS already spoke; avoid repeating.
                    runtime.actionTransparency?.tracker?.updateTarget(
                        bounds = null,
                        packageName = resolvedPkg,
                        label = ActionStepSpeechFormatter.openApp(label, agentLocale),
                    )
                }
                val version = ru.vox.assistant.data.actionmemory.AppPackageVersions
                    .versionCode(appContext, resolvedPkg)
                runtime.actionRecipeRecorder?.onOpenApp(
                    packageName = resolvedPkg,
                    appLabel = label,
                    appVersionCode = version,
                    success = result.ok,
                )
                val settleMode = ScreenSettleMode.NORMAL
                val after = if (result.ok) {
                    // Give the target activity time to publish a11y nodes, then settle.
                    delay(700)
                    NavigationToolSupport.settleAndCapture(service, settleMode, tracker)
                } else {
                    NavigationToolSupport.capture(service)
                }
                val outcome = if (result.ok) DeliveryOutcome.SENT else DeliveryOutcome.NOT_SENT
                NavigationToolSupport.wrapResult(
                    humanMessage = result.message,
                    outcome = outcome,
                    before = before,
                    after = after,
                    includeScreen = NavigationToolSupport.includeScreen(settleMode, tracker),
                    ok = result.ok,
                )
            },
            sendTelegram = { chat, text ->
                runtime.actionTransparency?.noteToolStep(
                    BuiltinTools.SEND_TELEGRAM_MESSAGE,
                    """{"chat":"$chat","text":"$text"}""",
                )
                val turn = currentCoroutineContext()[AssistRuntime.TelegramTurn]
                turn?.clearPendingHandoff()
                val planId = runtime.actionTransparency?.activePlanTaskId()
                TelegramResumeSendGuard.dispatch(chat, text, planId, turn?.receipts) {
                    val normalized = TelegramSendPlanner.normalizeChatAndText(chat, text)
                    val result = telegram.sendMessage(chat, text)
                    // Only recover a pre-send navigation failure. Never authorize a second
                    // generic Send after success, an ambiguous selection or an uncertain click.
                    if (!result.ok &&
                        TelegramSendRecoveryPolicy.shouldArmUiRecovery(result.message)
                    ) {
                        val recipient = normalized.chat
                        turn?.queries = TelegramSendPlanner.chatSearchQueries(recipient)
                        turn?.pendingChat = recipient
                        turn?.pendingText = normalized.text
                        turn?.beforeMessageCount = telegram.countVisibleMessages(
                            turn?.pendingText.orEmpty(),
                        )
                        turn?.sendStartedAt = java.time.Instant.now()
                    }
                    if (!result.ok &&
                        (
                            result.message.contains(
                                TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY,
                            ) ||
                                TurnFailureLedger.isUnconfirmedGoal(result.message)
                            )
                    ) {
                        val before = result.beforeMessageCount
                            ?: turn?.beforeMessageCount
                            ?: telegram.countVisibleMessages(
                                normalized.text,
                            )
                        val started =
                            result.sendStartedAtEpochMs?.let { java.time.Instant.ofEpochMilli(it) }
                                ?: turn?.sendStartedAt
                                ?: java.time.Instant.now()
                        TelegramResumeSendGuard.noteUnconfirmed(
                            chat = normalized.chat,
                            text = normalized.text,
                            planTaskId = planId,
                            beforeMessageCount = before,
                            sendStartedAt = started,
                        )
                        runtime.actionTransparency?.persistUnconfirmedTelegramSends()
                    }
                    when {
                        result.ok -> {
                            turn?.receipts?.remember(planId, normalized.chat, normalized.text)
                            TelegramResumeSendGuard.noteVerified(
                                normalized.chat,
                                normalized.text,
                                planId,
                            )
                            turn?.clearPendingHandoff()
                            runtime.actionTransparency?.persistUnconfirmedTelegramSends()
                            ToolResult.Ok(result.message)
                        }
                        result.message.contains(TelegramAdapter.MSG_RECIPIENT_AMBIGUOUS) ||
                            result.message.contains(TelegramAdapter.MSG_RECIPIENT_REQUIRED) ->
                            ToolResult.NeedsClarification(result.message)
                        else -> ToolResult.Err(result.message)
                    }
                }
            },
            uiAction = { args ->
                val service = VoxAccessibilityService.instance
                    ?: return@defaultRegistry ToolResult.Err(
                        ru.vox.feature.a11y.AccessibilityServiceMessages.DISCONNECTED,
                    )
                val tracker = runtime.actionTransparency?.tracker
                val parsed = UiActionArgsParser.parse(args)
                val action = parsed.action
                val node = parsed.nodeId
                val tapX = parsed.tapX
                val tapY = parsed.tapY
                val text = parsed.text
                val direction = parsed.direction
                val settleMode = parsed.settle
                val before = NavigationToolSupport.capture(service)
                val distilled = before.nodes
                val telegramTurn = currentCoroutineContext()[AssistRuntime.TelegramTurn]
                var telegramSendClickAllowed = false
                val scrollBackward = isScrollBackward(action, direction)
                val isScrollUntil = action in setOf("scroll_until_text", "scroll_until")
                val isScrollAction = !isScrollUntil && isScrollAction(action, direction)
                val isPointTap = action in setOf("click", "tap", "tap_node") &&
                    tapX != null &&
                    tapY != null
                val isClick = action in setOf("click", "tap", "tap_node")
                val clickSelector = when {
                    parsed.selector != null -> parsed.selector
                    node == null && isClick && !text.isNullOrBlank() && !isPointTap ->
                        UiNodeSelector.fromFlat(text = text)
                    else -> parsed.selector
                }
                val selectorMatched = if (
                    (isClick || action in setOf("set_text", "input_text", "type")) &&
                    node == null &&
                    clickSelector != null
                ) {
                    UiNodeSelectorMatcher.find(distilled, clickSelector)
                } else {
                    null
                }
                val scrollExcludedIds = mutableSetOf<Int>()
                val baseNodeId = node
                    ?: selectorMatched?.id
                    ?: if (isScrollAction) {
                        ScrollTargetPolicy.selectVerticalTarget(
                            candidates = ScrollTargetPolicy.fromDistilled(distilled),
                            excludedIds = scrollExcludedIds,
                            direction = if (scrollBackward) {
                                ScrollTargetPolicy.Direction.UP
                            } else {
                                ScrollTargetPolicy.Direction.DOWN
                            },
                        )?.id
                    } else {
                        null
                    }
                val baseNode = baseNodeId?.let { id ->
                    distilled.firstOrNull { it.id == id }
                } ?: selectorMatched
                fun refuse(msg: String): ToolResult = NavigationToolSupport.wrapResult(
                    humanMessage = msg,
                    outcome = DeliveryOutcome.NOT_SENT,
                    before = before,
                    after = before,
                    includeScreen = NavigationToolSupport.includeScreen(settleMode, tracker),
                    ok = false,
                )
                if (isPointTap &&
                    (
                        TelegramRecipientGate.isTelegramPackage(before.packageName) ||
                            distilled.any {
                                TelegramRecipientGate.isTelegramPackage(it.packageName)
                            }
                        )
                ) {
                    return@defaultRegistry refuse(
                        "В Telegram выберите элемент через read_screen вместо координат.",
                    )
                }
                if (isClick &&
                    !isPointTap &&
                    baseNode == null &&
                    (node != null || clickSelector != null)
                ) {
                    return@defaultRegistry refuse(
                        if (node != null) {
                            "node $node not found — call read_screen again"
                        } else {
                            "selector not found — call read_screen again"
                        },
                    )
                }
                if (isClick &&
                    node == null &&
                    clickSelector != null &&
                    ClickOcclusionPolicy.selectorCollidesWithTab(distilled, clickSelector)
                ) {
                    return@defaultRegistry refuse(
                        "selector matches both a navigation tab and a switch — use set_toggle with row_time",
                    )
                }
                val isClockScreen = ru.vox.assistant.device.AlarmClockUiClassifier
                    .isLikelyClockPackage(before.packageName)
                // A blind click on an alarm switch that this task targets becomes set_toggle.
                val goalForClick = if (isClick &&
                    !isPointTap &&
                    isClockScreen &&
                    ToggleSetPolicy.isToggleLike(baseNode)
                ) {
                    runtime.alarmContext.goalFor(ToggleSetPolicy.timeOf(baseNode))
                } else {
                    null
                }
                val isToggleSet = ToggleSetPolicy.isToggleAction(action) ||
                    goalForClick != null ||
                    (
                        isClick &&
                            !isPointTap &&
                            parsed.desiredChecked != null &&
                            ToggleSetPolicy.isToggleLike(baseNode)
                        )
                val desiredChecked = parsed.desiredChecked ?: goalForClick?.desiredChecked
                var toggleTarget: ScreenDistiller.DistilledNode? = null
                if (isToggleSet) {
                    if (desiredChecked == null) {
                        return@defaultRegistry refuse("set_toggle requires checked=true|false")
                    }
                    val timeHint = parsed.rowTime
                        ?: text?.takeIf { ToggleSetPolicy.isToggleAction(action) }
                        ?: parsed.selector?.textContains?.takeIf {
                            ToggleSetPolicy.extractTime(it) !=
                                null
                        }
                        ?: parsed.selector?.text?.takeIf { ToggleSetPolicy.extractTime(it) != null }
                    val resolution = ToggleSetPolicy.resolveTarget(
                        nodes = distilled,
                        nodeId = if (ToggleSetPolicy.isToggleAction(action)) node else baseNodeId,
                        selector = parsed.selector,
                        rowTime = timeHint,
                        rowSubtitle = parsed.rowSubtitle,
                    )
                    toggleTarget = resolution.node
                        ?: return@defaultRegistry refuse(
                            resolution.error
                                ?: "set_toggle target not found — call read_screen again",
                        )
                }
                var matchedNode = toggleTarget ?: baseNode
                if ((isClick || isToggleSet) &&
                    !isPointTap &&
                    matchedNode != null &&
                    ToggleSetPolicy.isToggleLike(matchedNode)
                ) {
                    val target = matchedNode
                    val alreadyDesired =
                        isToggleSet && ToggleSetPolicy.resolveChecked(target) == desiredChecked
                    val occlusion = if (alreadyDesired) {
                        null
                    } else {
                        ClickOcclusionPolicy.shouldRefuse(
                            target,
                            distilled,
                            service.occludingWindowBounds(),
                            service.isDistilledNodeVisible(target.id),
                        )
                    }
                    if (occlusion != null) {
                        VoxDebugLog.w(
                            "A11y",
                            "click occluded — ${occlusion.reason}; scrolling into view",
                        )
                        val device = alarmDevice(service, app, tracker)
                        val revealed = if (device.scroll(down = true)) {
                            device.settle()
                            val moved = device.read()
                            ToggleSetPolicy.rematch(target, moved)?.takeIf {
                                ClickOcclusionPolicy.shouldRefuse(
                                    it,
                                    moved,
                                    device.occludingWindows(),
                                ) ==
                                    null
                            }
                        } else {
                            null
                        }
                        matchedNode = revealed ?: return@defaultRegistry refuse(occlusion.message)
                    }
                }
                val resolvedNodeId = matchedNode?.id ?: baseNodeId
                val agentLocale = ru.vox.assistant.i18n.VoxLocale.agentLocale(app)
                val localeRu = agentLocale == AgentLocale.RU
                val nodeLabel = matchedNode?.text?.takeIf { it.isNotBlank() }
                    ?: matchedNode?.desc?.takeIf { it.isNotBlank() }
                val spoken = when {
                    isToggleSet -> ClickTargetLabelPolicy.overlayAndSpeechLabel(
                        matchedNode,
                        desiredChecked,
                        localeRu,
                    )
                    isClick && ToggleSetPolicy.isToggleLike(matchedNode) ->
                        ClickTargetLabelPolicy.overlayAndSpeechLabel(matchedNode, null, localeRu)
                    isClick -> ActionStepSpeechFormatter.clickElement(nodeLabel, agentLocale)
                    action in setOf("set_text", "input_text", "type") ->
                        ActionStepSpeechFormatter.enterText(text, agentLocale)
                    isScrollUntil || isScrollAction ->
                        ActionStepSpeechFormatter.scroll(agentLocale)
                    action in setOf("navigate_back", "back") ->
                        ActionStepSpeechFormatter.goBack(agentLocale)
                    else -> null
                }
                if ((isClick || isToggleSet) && !matchedNode?.row.isNullOrBlank()) {
                    VoxDebugLog.i(
                        "A11y",
                        "click target id=${matchedNode?.id} row=${matchedNode?.row} " +
                            "bounds=[${matchedNode?.left},${matchedNode?.top}," +
                            "${matchedNode?.right},${matchedNode?.bottom}] label=$spoken",
                    )
                }
                val argsForSpeech = if (nodeLabel != null) {
                    val escaped = nodeLabel.replace("\"", "'")
                    if (args.contains("\"label\"")) {
                        args
                    } else {
                        args.trim().removeSuffix("}").let { base ->
                            val sep = if (base.endsWith("{") || base.isBlank()) "" else ","
                            """$base$sep"label":"$escaped"}"""
                        }
                    }
                } else {
                    args
                }
                runtime.actionTransparency?.noteToolStep(
                    toolName = BuiltinTools.UI_ACTION,
                    argsJson = argsForSpeech,
                    spokenOverride = spoken,
                )

                if (isScrollUntil) {
                    val targetSelector = UiActionArgsParser.selectorForScrollOrWait(parsed)
                        ?: return@defaultRegistry ToolResult.Err(
                            "scroll_until_text requires text / text_contains / selector",
                        )
                    val scrollResult = ScrollUntilTextPolicy.scrollUntil(
                        selector = targetSelector,
                        maxScrolls = ScrollUntilTextPolicy.clampMaxScrolls(parsed.maxScrolls),
                        scrollBackward = scrollBackward ||
                            direction.equals("up", ignoreCase = true),
                        shouldAbort = { NavigationToolSupport.shouldAbort(tracker) },
                        read = { NavigationToolSupport.scrollUntilSnapshot(service) },
                        scrollOnce = { backward ->
                            val dir = if (backward) {
                                ScrollTargetPolicy.Direction.UP
                            } else {
                                ScrollTargetPolicy.Direction.DOWN
                            }
                            val guarded = ScrollTargetPolicy.scrollWithTabGuard(
                                direction = dir,
                                excludedIds = mutableSetOf(),
                                readNodes = { service.currentDistilledNodes() },
                                scrollNode = { id, down ->
                                    val result = service.performVerticalScroll(id, down)
                                    result.ok to result.method
                                },
                                clickNode = { id -> service.performSemanticClick(id) },
                                settle = {
                                    NavigationToolSupport.settleAndCapture(
                                        service,
                                        if (settleMode == ScreenSettleMode.NONE) {
                                            ScreenSettleMode.FAST
                                        } else {
                                            settleMode
                                        },
                                        tracker,
                                    )
                                    Unit
                                },
                                log = { line -> VoxDebugLog.i("A11y", line) },
                            )
                            guarded.ok
                        },
                        settleAfterScroll = suspend {
                            NavigationToolSupport.settleAndCapture(
                                service,
                                if (settleMode == ScreenSettleMode.NONE) {
                                    ScreenSettleMode.FAST
                                } else {
                                    settleMode
                                },
                                tracker,
                            )
                            Unit
                        },
                    )
                    val human = when {
                        scrollResult.aborted -> "Прокрутка прервана (пауза)"
                        scrollResult.matched ->
                            spoken ?: ActionStepSpeechFormatter.scroll(agentLocale)
                        scrollResult.endOfList ->
                            "Конец списка — цель не найдена"
                        else -> "Цель не найдена после прокрутки"
                    }
                    val outcome = when {
                        scrollResult.matched -> DeliveryOutcome.SENT
                        scrollResult.aborted -> DeliveryOutcome.UNKNOWN
                        else -> DeliveryOutcome.NOT_SENT
                    }
                    val payload = PostActionScreenPayload.formatScrollUntil(
                        message = human,
                        outcome = outcome,
                        matched = scrollResult.matched,
                        scrollsPerformed = scrollResult.scrollsPerformed,
                        matchedNodeId = scrollResult.matchedNodeId,
                        windowChanged = scrollResult.windowChanged,
                        appChanged = scrollResult.appChanged,
                        screenJson = scrollResult.screenJson.takeIf {
                            NavigationToolSupport.includeScreen(settleMode, tracker)
                        },
                        aborted = scrollResult.aborted,
                        endOfList = scrollResult.endOfList,
                    )
                    if (scrollResult.matched && isClockScreen) {
                        runtime.alarmContext.noteTouched(ToggleSetPolicy.extractTime(text))
                    }
                    runtime.actionRecipeRecorder?.onUiAction(
                        action = action.orEmpty(),
                        node = scrollResult.matchedNodeId?.let { id ->
                            distilled.firstOrNull { it.id == id }
                        },
                        textArg = text,
                        success = scrollResult.matched,
                    )
                    return@defaultRegistry if (scrollResult.matched || scrollResult.aborted) {
                        ToolResult.Ok(payload)
                    } else {
                        ToolResult.Err(payload)
                    }
                }

                data class RawUi(
                    val ok: Boolean,
                    val message: String,
                    val targetFound: Boolean,
                    val extra: Map<String, kotlinx.serialization.json.JsonElement> = emptyMap(),
                )
                val raw: RawUi = when {
                    isToggleSet -> {
                        val target = matchedNode!!
                        val desired = desiredChecked!!
                        val toggleSettle = if (settleMode ==
                            ScreenSettleMode.NONE
                        ) {
                            ScreenSettleMode.FAST
                        } else {
                            settleMode
                        }
                        val result = ToggleSetPolicy.execute(
                            target = target,
                            desired = desired,
                            guard = runtime.toggleFlapGuard,
                            read = { service.currentDistilledNodes() },
                            click = { n ->
                                service.performSemanticClick(
                                    n.id,
                                    highlightLabel = spoken,
                                    toggleOnly = true,
                                )
                            },
                            settle = {
                                NavigationToolSupport.settleAndCapture(
                                    service,
                                    toggleSettle,
                                    tracker,
                                )
                                Unit
                            },
                            localeRu = localeRu,
                            log = { VoxDebugLog.i("A11y", it) },
                        )
                        if (result.verified && desired && isClockScreen) {
                            runtime.alarmContext.noteTouched(ToggleSetPolicy.timeOf(target))
                        }
                        RawUi(
                            ok = result.verified,
                            message = if (result.blocked) {
                                "${ToggleFlapGuard.BLOCKED_MESSAGE}; ${result.message}"
                            } else {
                                result.message
                            },
                            targetFound = true,
                            extra = toggleResultExtra(result),
                        )
                    }
                    isClick -> {
                        when {
                            isPointTap -> {
                                val x = tapX!!
                                val y = tapY!!
                                VoxDebugLog.i("A11y", "vision/point tap ($x,$y)")
                                val ok = service.performGestureTapAtPoint(x, y)
                                RawUi(
                                    ok = ok,
                                    message = if (ok) {
                                        spoken
                                            ?: ActionStepSpeechFormatter.clickElement(
                                                nodeLabel ?: "($x,$y)",
                                                agentLocale,
                                            )
                                    } else {
                                        "tap at ($x,$y) failed"
                                    },
                                    targetFound = true,
                                )
                            }
                            resolvedNodeId != null -> {
                                val toggle = ToggleSetPolicy.isToggleLike(matchedNode)
                                val rowKey = if (toggle) {
                                    ToggleSetPolicy.rowIdentity(
                                        matchedNode,
                                    ).orEmpty()
                                } else {
                                    ""
                                }
                                if (toggle &&
                                    !runtime.toggleFlapGuard.tryRecordFlip(rowKey)
                                ) {
                                    VoxDebugLog.w(
                                        "A11y",
                                        ToggleFlapGuard.BLOCKED_LOG + " key=$rowKey",
                                    )
                                    val fresh = ToggleSetPolicy.resolveChecked(
                                        ToggleSetPolicy.rematch(
                                            matchedNode!!,
                                            service.currentDistilledNodes(),
                                        ),
                                    )
                                    RawUi(
                                        ok = false,
                                        message = ToggleFlapGuard.BLOCKED_MESSAGE,
                                        targetFound = true,
                                        extra = mapOf(
                                            "after" to
                                                (fresh?.let { JsonPrimitive(it) } ?: JsonNull),
                                        ),
                                    )
                                } else {
                                    val sendGate = TelegramRecipientGate.beforeTypeOrSend(
                                        nodes = distilled,
                                        packageName = before.packageName,
                                        expectedChatQueries =
                                        telegramTurn?.queries.orEmpty(),
                                        targetNode = matchedNode,
                                        action = TelegramRecipientGate.Action.CLICK_SEND,
                                    )
                                    if (!sendGate.allowed || sendGate.evidence != null) {
                                        telegramTurn?.queries = emptyList()
                                    }
                                    if (!sendGate.allowed) {
                                        RawUi(
                                            ok = false,
                                            message = sendGate.abortMessage
                                                ?: TelegramAdapter.MSG_RECIPIENT_UNVERIFIED,
                                            targetFound = true,
                                        )
                                    } else {
                                        val uiBlock = if (sendGate.evidence !=
                                            null
                                        ) {
                                            TelegramUiSendDecision.blockUiSendIfNeeded(
                                                telegramTurn?.pendingChat,
                                                telegramTurn?.pendingText,
                                                runtime.actionTransparency
                                                    ?.activePlanTaskId()
                                                    .orEmpty(),
                                            )
                                        } else {
                                            null
                                        }
                                        if (uiBlock != null) {
                                            RawUi(
                                                ok = false,
                                                message = uiBlock,
                                                targetFound = true,
                                            )
                                        } else {
                                            // Gate evaluated a Send target (evidence present).
                                            if (sendGate.evidence != null) {
                                                telegramSendClickAllowed = true
                                            }
                                            val ok = service.performSemanticClick(
                                                resolvedNodeId,
                                                highlightLabel = spoken,
                                                toggleOnly = toggle,
                                            )
                                            if (ok &&
                                                toggle &&
                                                isClockScreen &&
                                                ToggleSetPolicy.resolveChecked(matchedNode) == false
                                            ) {
                                                runtime.alarmContext.noteTouched(
                                                    ToggleSetPolicy.timeOf(matchedNode),
                                                )
                                            }
                                            RawUi(
                                                ok = ok,
                                                message = if (ok) {
                                                    spoken
                                                        ?: ActionStepSpeechFormatter.clickElement(
                                                            nodeLabel,
                                                            agentLocale,
                                                        )
                                                } else {
                                                    "click failed"
                                                },
                                                targetFound = true,
                                            )
                                        }
                                    }
                                }
                            }
                            else -> RawUi(
                                ok = false,
                                message = "node, selector, or x/y required",
                                targetFound = false,
                            )
                        }
                    }
                    action in setOf("set_text", "input_text", "type") -> {
                        val id = resolvedNodeId
                        if (id == null) {
                            RawUi(
                                ok = false,
                                message = "node or selector required",
                                targetFound = false,
                            )
                        } else {
                            val target = distilled.firstOrNull { it.id == id }
                            val gate = TelegramRecipientGate.beforeTypeOrSend(
                                nodes = distilled,
                                packageName = before.packageName,
                                expectedChatQueries = telegramTurn?.queries.orEmpty(),
                                targetNode = target,
                                action = TelegramRecipientGate.Action.SET_TEXT,
                            )
                            if (!gate.allowed) {
                                telegramTurn?.queries = emptyList()
                                RawUi(
                                    ok = false,
                                    message = gate.abortMessage
                                        ?: TelegramAdapter.MSG_RECIPIENT_UNVERIFIED,
                                    targetFound = true,
                                )
                            } else {
                                val ok = service.performSetText(id, text.orEmpty())
                                RawUi(
                                    ok = ok,
                                    message = if (ok) {
                                        spoken
                                            ?: ActionStepSpeechFormatter.enterText(
                                                text,
                                                agentLocale,
                                            )
                                    } else {
                                        "set_text failed"
                                    },
                                    targetFound = true,
                                )
                            }
                        }
                    }
                    else -> {
                        if (isScrollAction) {
                            if (node != null) {
                                val id = resolvedNodeId
                                if (id == null) {
                                    RawUi(
                                        ok = false,
                                        message = "scroll failed: no scrollable node",
                                        targetFound = false,
                                    )
                                } else {
                                    val result = service.performVerticalScroll(
                                        id,
                                        down = !scrollBackward,
                                    )
                                    RawUi(
                                        ok = result.ok,
                                        message = if (result.ok) {
                                            spoken ?: ActionStepSpeechFormatter.scroll(agentLocale)
                                        } else {
                                            "scroll failed"
                                        },
                                        targetFound = true,
                                    )
                                }
                            } else {
                                val dir = if (scrollBackward) {
                                    ScrollTargetPolicy.Direction.UP
                                } else {
                                    ScrollTargetPolicy.Direction.DOWN
                                }
                                val guarded = ScrollTargetPolicy.scrollWithTabGuard(
                                    direction = dir,
                                    excludedIds = scrollExcludedIds,
                                    readNodes = { service.currentDistilledNodes() },
                                    scrollNode = { id, down ->
                                        val result = service.performVerticalScroll(id, down)
                                        result.ok to result.method
                                    },
                                    clickNode = { id -> service.performSemanticClick(id) },
                                    settle = {
                                        NavigationToolSupport.settleAndCapture(
                                            service,
                                            if (settleMode == ScreenSettleMode.NONE) {
                                                ScreenSettleMode.FAST
                                            } else {
                                                settleMode
                                            },
                                            tracker,
                                        )
                                        Unit
                                    },
                                    log = { line -> VoxDebugLog.i("A11y", line) },
                                )
                                RawUi(
                                    ok = guarded.ok,
                                    message = when {
                                        guarded.ok ->
                                            spoken ?: ActionStepSpeechFormatter.scroll(agentLocale)
                                        guarded.message != null -> guarded.message!!
                                        else -> "scroll failed: no scrollable node"
                                    },
                                    targetFound = guarded.nodeId != null || guarded.attempts > 0,
                                )
                            }
                        } else {
                            when (action) {
                                "navigate_back", "back" -> {
                                    val ok = service.performGlobalBack()
                                    RawUi(
                                        ok = ok,
                                        message = if (ok) {
                                            spoken ?: ActionStepSpeechFormatter.goBack(agentLocale)
                                        } else {
                                            "navigate_back failed"
                                        },
                                        targetFound = true,
                                    )
                                }
                                else -> RawUi(
                                    ok = false,
                                    message = "Unknown action: $action",
                                    targetFound = false,
                                )
                            }
                        }
                    }
                }

                val after = if (raw.ok && !isToggleSet) {
                    NavigationToolSupport.settleAndCapture(service, settleMode, tracker)
                } else {
                    NavigationToolSupport.capture(service)
                }
                val outcome = when {
                    raw.ok && raw.targetFound -> DeliveryOutcome.SENT
                    !raw.targetFound || !raw.ok -> DeliveryOutcome.NOT_SENT
                    else -> DeliveryOutcome.UNKNOWN
                }
                val toolResult = NavigationToolSupport.wrapResult(
                    humanMessage = raw.message,
                    outcome = outcome,
                    before = before,
                    after = after,
                    includeScreen = NavigationToolSupport.includeScreen(settleMode, tracker),
                    ok = raw.ok,
                    extra = raw.extra,
                )
                if (isToggleSet) {
                    runtime.actionRecipeRecorder?.onUiAction(
                        action = "set_toggle",
                        node = matchedNode,
                        textArg = desiredChecked.toString(),
                        success = raw.ok,
                    )
                } else {
                    runtime.actionRecipeRecorder?.onUiAction(
                        action = action.orEmpty(),
                        node = matchedNode,
                        textArg = text,
                        success = raw.ok,
                    )
                }
                val settled = runtime.settleTelegramUiSendClick(
                    telegram = telegram,
                    turn = telegramTurn,
                    sendClickSucceeded = raw.ok && telegramSendClickAllowed,
                )
                settled ?: toolResult
            },
            analyzeScreenVision = { question, ctx ->
                val agentLocale = ru.vox.assistant.i18n.VoxLocale.agentLocale(app)
                val localeIsRu = agentLocale == AgentLocale.RU
                val visionSettings = app.settingsStore.loadVisionSettings()
                val callsThisTurn = ctx.extras["vision_calls_this_turn"]?.toIntOrNull() ?: 0
                val latestRead = ctx.extras["latest_read_screen"] ?: ctx.screenJson
                val stallHint = ctx.extras["stall_recovery_hint"]?.equals("true", true) == true
                val userText = ctx.extras["user_text"]
                val gate = VisionFallbackGate.evaluate(
                    enabled = visionSettings.enabled,
                    callsThisTurn = callsThisTurn,
                    latestReadScreenJson = latestRead,
                    userText = userText,
                    stallRecoveryHint = stallHint,
                    localeIsRu = localeIsRu,
                )
                if (!gate.allowed) {
                    return@defaultRegistry ToolResult.Err(
                        VisionFallbackGate.refusalMessage(gate, localeIsRu)
                            .removePrefix("error: "),
                    )
                }
                val service = VoxAccessibilityService.instance
                    ?: return@defaultRegistry ToolResult.Err(
                        if (localeIsRu) {
                            "A11y сервис не активен"
                        } else {
                            "Accessibility service inactive"
                        },
                    )
                runtime.actionTransparency?.noteToolStep(
                    BuiltinTools.ANALYZE_SCREEN_VISION,
                    """{"question":"${question.take(80).replace("\"", "'")}"}""",
                )
                val capture = service.captureSecureScreenshotForVision(
                    enabled = visionSettings.enabled,
                    callsThisTurn = callsThisTurn,
                    localeIsRu = localeIsRu,
                )
                when (capture) {
                    is SecureScreenshotCapturer.CaptureResult.Err -> {
                        ToolResult.Err(
                            "${capture.block.code} — ${capture.block.message(localeIsRu)}",
                        )
                    }
                    is SecureScreenshotCapturer.CaptureResult.Ok -> {
                        val shot = capture.success
                        VoxDebugLog.i(
                            "Vision",
                            "analyze_screen_vision meta w=${shot.width} h=${shot.height} " +
                                "jpegBytes=${shot.jpegByteSize} elapsedMs=${shot.elapsedMs} " +
                                "reason=${gate.reasonCode}",
                        )
                        val visionConfig = app.settingsStore.resolveVisionLlmConfig()
                        val client = VisionLlmClient(visionConfig)
                        when (
                            val vision = client.analyze(
                                question = question,
                                jpegBase64 = shot.base64Jpeg,
                                width = shot.width,
                                height = shot.height,
                            )
                        ) {
                            is VisionLlmClient.Result.Success -> {
                                ToolResult.Ok(
                                    "vision analysis (${shot.width}x${shot.height}):\n" +
                                        vision.analysisText.trim(),
                                )
                            }
                            is VisionLlmClient.Result.Failure -> {
                                val code = vision.code?.let { "$it — " }.orEmpty()
                                ToolResult.Err("$code${vision.message}")
                            }
                        }
                    }
                }
            },
            readScreen = { ctx ->
                runtime.actionTransparency?.noteToolStep(BuiltinTools.READ_SCREEN, "{}")
                val service = VoxAccessibilityService.instance
                if (service == null) {
                    return@defaultRegistry ToolResult.Err(
                        ru.vox.feature.a11y.AccessibilityServiceMessages.DISCONNECTED,
                    )
                }
                val json = ScreenSnapshotWaiter.awaitNonEmpty(
                    read = {
                        VoxAccessibilityService.instance?.currentScreenJson()
                            ?: ctx.screenJson
                            ?: "[]"
                    },
                )
                val nodeCount = ScreenSnapshotWaiter.nodeCount(json)
                val pkg = service.lastSnapshotPackage()
                VoxDebugLog.d(
                    "A11y",
                    "read_screen pkg=${pkg ?: "?"} " +
                        "windows=${service.interactiveWindowCount()} " +
                        "nodes≈$nodeCount bytes=${json.length}",
                )
                if (TelegramRecipientGate.isTelegramPackage(pkg)) {
                    val nodes = service.currentDistilledNodes()
                    when (
                        val check = TelegramResumeSendGuard.evaluateScreenCheck(
                            nodes = nodes,
                            packageName = pkg,
                            allowAskUser = runtime.resumeGuardAllowAsk,
                            planTaskId = runtime.actionTransparency
                                ?.activePlanTaskId()
                                .orEmpty(),
                        )
                    ) {
                        is TelegramResumeSendGuard.ScreenCheckResult.AlreadySent -> {
                            val turn = currentCoroutineContext()[AssistRuntime.TelegramTurn]
                            turn?.receipts?.remember(
                                runtime.actionTransparency?.activePlanTaskId(),
                                check.chat,
                                check.text,
                            )
                            turn?.clearPendingHandoff()
                            runtime.actionTransparency?.persistUnconfirmedTelegramSends()
                            return@defaultRegistry ToolResult.GoalAchieved(
                                identityTool = BuiltinTools.SEND_TELEGRAM_MESSAGE,
                                identityArgsJson = TurnFailureLedger.telegramIdentityArgsJson(
                                    check.chat,
                                ),
                                summary = "Сообщение уже в чате «${check.chat}» — " +
                                    "повторная отправка не нужна.",
                            )
                        }
                        is TelegramResumeSendGuard.ScreenCheckResult.AskUser -> {
                            return@defaultRegistry ToolResult.NeedsClarification(check.question)
                        }
                        is TelegramResumeSendGuard.ScreenCheckResult.TargetChatOpen -> {
                            runtime.actionTransparency?.persistUnconfirmedTelegramSends()
                        }
                        TelegramResumeSendGuard.ScreenCheckResult.NoMatch -> Unit
                    }
                }
                ToolResult.Ok(json)
            },
            callContact = { nameOrNumber ->
                runtime.actionTransparency?.noteToolStep(
                    BuiltinTools.CALL_CONTACT,
                    """{"name":"$nameOrNumber"}""",
                )
                val result = ContactCaller.call(appContext, nameOrNumber)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            callTelegram = { nameOrNumber ->
                runtime.actionTransparency?.noteToolStep(
                    BuiltinTools.CALL_TELEGRAM,
                    """{"name":"$nameOrNumber"}""",
                )
                val result = TelegramCaller.call(
                    appContext,
                    nameOrNumber,
                    memoryFacts = memory.memoryFactsForPrompt(),
                )
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            setAlarm = { hour, minute, message ->
                runtime.actionTransparency?.noteToolStep(
                    BuiltinTools.SET_ALARM,
                    """{"hour":$hour,"minute":$minute,"message":"${message.orEmpty()}"}""",
                )
                val locale = ru.vox.assistant.i18n.VoxLocale.agentLocale(app)
                val service = VoxAccessibilityService.instance
                val clocksDefault = app.defaultAppsStore
                    .get(DefaultAppCategory.CLOCKS)
                    ?.packageName
                val alarmTime = ru.vox.core.data.goal.GoalTimestampVerifier.formatClockTime(
                    hour,
                    minute,
                )
                if (alarmTime != null) {
                    runtime.alarmContext.noteSetAlarm(alarmTime)
                    if (service != null) {
                        val nodes = service.currentDistilledNodes()
                        val pkg = service.lastSnapshotPackage()
                        val clockOpen =
                            ru.vox.assistant.device.AlarmClockUiClassifier.isLikelyClockPackage(
                                pkg,
                            ) ||
                                (
                                    clocksDefault != null &&
                                        pkg.equals(clocksDefault, ignoreCase = true)
                                    )
                        val existing = if (clockOpen) {
                            AlarmGoalVerifier.existingOneOff(
                                nodes,
                                alarmTime,
                                message,
                            )
                        } else {
                            null
                        }
                        if (existing != null &&
                            ClickOcclusionPolicy.shouldRefuse(existing, nodes) == null
                        ) {
                            val localeRu = locale == AgentLocale.RU
                            val label = ClickTargetLabelPolicy.overlayAndSpeechLabel(
                                existing,
                                true,
                                localeRu,
                            )
                            val result = ToggleSetPolicy.execute(
                                target = existing,
                                desired = true,
                                guard = runtime.toggleFlapGuard,
                                read = { service.currentDistilledNodes() },
                                click = { n ->
                                    service.performSemanticClick(
                                        n.id,
                                        highlightLabel = label,
                                        toggleOnly = true,
                                    )
                                },
                                settle = {
                                    NavigationToolSupport.settleAndCapture(
                                        service,
                                        ScreenSettleMode.NORMAL,
                                        runtime.actionTransparency?.tracker,
                                    )
                                    Unit
                                },
                                localeRu = localeRu,
                                log = { VoxDebugLog.i("A11y", it) },
                            )
                            VoxDebugLog.i(
                                "AlarmClock",
                                "reuse existing one-off $alarmTime verified=${result.verified}",
                            )
                            val summary = AlarmGoalVerifier.verify(
                                service.currentDistilledNodes(),
                                AlarmGoalVerifier.Goal(alarmTime, true),
                                localeRu,
                            ).honestMessage
                            return@defaultRegistry if (result.verified) {
                                ToolResult.Ok(
                                    summary,
                                )
                            } else {
                                ToolResult.Err(summary)
                            }
                        }
                    }
                }
                ru.vox.assistant.device.AlarmClockPostLaunch.setAlarmVerified(
                    hour = hour,
                    minute = minute,
                    locale = locale,
                    a11yActive = service != null,
                    preferredClockPackage = clocksDefault,
                    readScreen = {
                        val svc = VoxAccessibilityService.instance
                        val json = svc?.currentScreenJson() ?: "[]"
                        ru.vox.assistant.device.AlarmClockPostLaunch.ScreenRead(
                            packageName = svc?.lastSnapshotPackage(),
                            json = json,
                        )
                    },
                    launch = {
                        ru.vox.assistant.device.AlarmClockActions.setAlarm(
                            context = appContext,
                            hour = hour,
                            minute = minute,
                            message = message,
                            skipUi = true,
                        )
                    },
                )
            },
            setTimer = { lengthSeconds, message ->
                runtime.actionTransparency?.noteToolStep(
                    BuiltinTools.SET_TIMER,
                    """{"length_seconds":$lengthSeconds,"message":"${message.orEmpty()}"}""",
                )
                val locale = ru.vox.assistant.i18n.VoxLocale.agentLocale(app)
                val service = VoxAccessibilityService.instance
                val clocksDefault = app.defaultAppsStore
                    .get(DefaultAppCategory.CLOCKS)
                    ?.packageName
                ru.vox.assistant.device.AlarmClockPostLaunch.setTimerVerified(
                    lengthSeconds = lengthSeconds,
                    locale = locale,
                    a11yActive = service != null,
                    preferredClockPackage = clocksDefault,
                    readScreen = {
                        val svc = VoxAccessibilityService.instance
                        val json = svc?.currentScreenJson() ?: "[]"
                        ru.vox.assistant.device.AlarmClockPostLaunch.ScreenRead(
                            packageName = svc?.lastSnapshotPackage(),
                            json = json,
                        )
                    },
                    launch = {
                        ru.vox.assistant.device.AlarmClockActions.setTimer(
                            context = appContext,
                            lengthSeconds = lengthSeconds,
                            message = message,
                            skipUi = true,
                        )
                    },
                )
            },
            getWeather = { city ->
                runtime.actionTransparency?.noteToolStep(
                    BuiltinTools.GET_WEATHER,
                    """{"city":"${city.orEmpty()}"}""",
                )
                weather.getWeather(city)
            },
            rememberFact = { text ->
                val fact = memory.addFact(
                    text = text,
                    source = ru.vox.assistant.data.MemoryFactSource.MANUAL,
                )
                ToolResult.Ok("Запомнил: ${fact.text}")
            },
            forgetFact = { query ->
                runtime.actionRecipeRecorder?.onToolUsed(BuiltinTools.FORGET_FACT)
                if (ru.vox.assistant.ui.assistant.deleteBoundFact(memory, query)) {
                    ToolResult.Ok("Забыл факт.")
                } else {
                    ToolResult.Err("Факт не найден.")
                }
            },
            createNote = { title, body ->
                runtime.actionTransparency?.noteToolStep(
                    BuiltinTools.CREATE_NOTE,
                    """{"title":"${title.orEmpty()}","body":"$body"}""",
                )
                val notesDefault = app.defaultAppsStore
                    .get(DefaultAppCategory.NOTES)
                    ?.packageName
                val result = NotesCreator.create(
                    appContext,
                    title,
                    body,
                    preferredPackageName = notesDefault,
                )
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            composeEmail = { to, subject, body ->
                runtime.actionTransparency?.noteToolStep(
                    BuiltinTools.COMPOSE_EMAIL,
                    """{"to":"$to","subject":"${subject.orEmpty()}","body":"${body.orEmpty()}"}""",
                )
                val mailDefault = app.defaultAppsStore
                    .get(DefaultAppCategory.MAIL)
                    ?.packageName
                val result = ru.vox.assistant.device.EmailComposer.compose(
                    context = appContext,
                    to = to,
                    subject = subject,
                    body = body,
                    preferredPackageName = mailDefault,
                )
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            openUrl = { url ->
                runtime.actionTransparency?.noteToolStep(
                    BuiltinTools.OPEN_URL,
                    """{"url":"$url"}""",
                )
                val tracker = runtime.actionTransparency?.tracker
                val service = VoxAccessibilityService.instance
                val before = NavigationToolSupport.capture(service)
                val browserDefault = app.defaultAppsStore
                    .get(DefaultAppCategory.BROWSER)
                    ?.packageName
                val result = ru.vox.assistant.device.UrlOpener.open(
                    context = appContext,
                    url = url,
                    preferredPackageName = browserDefault,
                )
                val settleMode = ScreenSettleMode.NORMAL
                val after = if (result.ok && service != null) {
                    delay(700)
                    val settled = NavigationToolSupport.settleAndCapture(
                        service,
                        settleMode,
                        tracker,
                    )
                    // Prefer a non-empty tree after browser launch (same as read_screen).
                    val filled = ScreenSnapshotWaiter.awaitNonEmpty(
                        read = { service.currentScreenJson() },
                        timeoutMs = 2_500L,
                    )
                    if (!ScreenSnapshotWaiter.isEmptySnapshot(filled)) {
                        NavigationToolSupport.capture(service)
                    } else {
                        settled
                    }
                } else {
                    NavigationToolSupport.capture(service)
                }
                val humanMessage = when {
                    result.ok && service == null ->
                        "${result.message}. Экран прочитать не удалось: " +
                            ru.vox.feature.a11y.AccessibilityServiceMessages.DISCONNECTED
                    else -> result.message
                }
                NavigationToolSupport.wrapResult(
                    humanMessage = humanMessage,
                    outcome = if (result.ok) DeliveryOutcome.SENT else DeliveryOutcome.NOT_SENT,
                    before = before,
                    after = after,
                    includeScreen = service != null &&
                        NavigationToolSupport.includeScreen(settleMode, tracker),
                    ok = result.ok,
                )
            },
            waitFor = { args ->
                val service = VoxAccessibilityService.instance
                    ?: return@defaultRegistry ToolResult.Err(
                        ru.vox.feature.a11y.AccessibilityServiceMessages.DISCONNECTED,
                    )
                val tracker = runtime.actionTransparency?.tracker
                val parsed = UiActionArgsParser.parse(args)
                val selector = UiActionArgsParser.selectorForScrollOrWait(parsed)
                    ?: parsed.selector
                if (parsed.packageName.isNullOrBlank() &&
                    (selector == null || !selector.hasIdentifyingField())
                ) {
                    return@defaultRegistry ToolResult.Err(
                        "wait_for requires package_name and/or text/text_contains/content_desc/resource_id",
                    )
                }
                runtime.actionTransparency?.noteToolStep(
                    BuiltinTools.WAIT_FOR,
                    args,
                )
                val result = WaitForPolicy.await(
                    packageName = parsed.packageName,
                    selector = selector,
                    timeoutMs = parsed.timeoutMs ?: WaitForPolicy.DEFAULT_TIMEOUT_MS,
                    shouldAbort = { NavigationToolSupport.shouldAbort(tracker) },
                    read = { NavigationToolSupport.waitForSnapshot(service) },
                )
                val payload = PostActionScreenPayload.formatWaitFor(
                    matched = result.matched,
                    elapsedMs = result.elapsedMs,
                    packageName = result.packageName,
                    matchedNodeId = result.matchedNodeId,
                    screenJson = result.screenJson,
                    aborted = result.aborted,
                )
                ToolResult.Ok(payload)
            },
            listPlanTasks = {
                runtime.actionTransparency?.listPlanTasks()
                    ?: ToolResult.Ok("План недоступен.")
            },
            addPlanTask = { title, details, note ->
                runtime.actionTransparency?.addPlanTask(title, details, note)
                    ?: ToolResult.Err("План недоступен.")
            },
            editPlanTask = { idOrTitle, title, details, note ->
                runtime.actionTransparency?.editPlanTask(idOrTitle, title, details, note)
                    ?: ToolResult.Err("План недоступен.")
            },
            deletePlanTask = { idOrTitle, confirmedTitle, confirmedDetails ->
                runtime.actionRecipeRecorder?.onToolUsed(BuiltinTools.DELETE_PLAN_TASK)
                runtime.actionTransparency?.deletePlanTask(
                    idOrTitle,
                    confirmedTitle,
                    confirmedDetails,
                ) ?: ToolResult.Err("План недоступен.")
            },
            pauseCurrentTask = {
                runtime.actionRecipeRecorder?.markInterrupted()
                runtime.actionTransparency?.pauseCurrentTask(cancel = true)
                    ?: ToolResult.Err("План недоступен.")
            },
            getLastAction = {
                runtime.actionTransparency?.getLastAction()
                    ?: ToolResult.Ok("Последний шаг неизвестен.")
            },
            resumePlanTask = { idOrTitle ->
                runtime.actionTransparency?.resumePlanTask(idOrTitle)
                    ?: ToolResult.Err("План недоступен.")
            },
        )
        val systemPrefs = app.systemApiPreferences
        val systemApiTools = SystemApiTools.tools(
            searchContacts = { query ->
                SystemApiToolGate.ensure(appContext, systemPrefs, SystemApiKind.CONTACTS)
                    ?.let { return@tools it }
                val result = ContactsRepository.search(appContext, query)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            createContact = { name, phone, email ->
                SystemApiToolGate.ensure(appContext, systemPrefs, SystemApiKind.CONTACTS)
                    ?.let { return@tools it }
                val result = ContactsRepository.create(appContext, name, phone, email)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            callPhone = { phone ->
                SystemApiToolGate.ensure(appContext, systemPrefs, SystemApiKind.CALLS)
                    ?.let { return@tools it }
                val result = ContactCaller.call(appContext, phone)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            getCallLog = { limit ->
                SystemApiToolGate.ensure(appContext, systemPrefs, SystemApiKind.CALLS)
                    ?.let { return@tools it }
                val result = CallLogRepository.getCallLog(appContext, limit ?: 20)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            readSms = { limit, sender ->
                SystemApiToolGate.ensure(appContext, systemPrefs, SystemApiKind.SMS)
                    ?.let { return@tools it }
                val result = SmsRepository.readSms(appContext, limit ?: 20, sender)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            sendSms = { phone, text ->
                SystemApiToolGate.ensure(appContext, systemPrefs, SystemApiKind.SMS)
                    ?.let { return@tools it }
                val result = SmsRepository.sendSms(appContext, phone, text)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            listCalendarEvents = { from, to, limit ->
                SystemApiToolGate.ensure(appContext, systemPrefs, SystemApiKind.CALENDAR)
                    ?.let { return@tools it }
                val result = CalendarRepository.listEvents(
                    appContext,
                    fromIso = from,
                    toIso = to,
                    limit = limit ?: 20,
                )
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            createCalendarEvent = { title, start, end, description, location ->
                SystemApiToolGate.ensure(appContext, systemPrefs, SystemApiKind.CALENDAR)
                    ?.let { return@tools it }
                val result = CalendarRepository.createEvent(
                    appContext,
                    title = title,
                    startIso = start,
                    endIso = end,
                    description = description,
                    location = location,
                )
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            deleteCalendarEvent = { eventId ->
                SystemApiToolGate.ensure(appContext, systemPrefs, SystemApiKind.CALENDAR)
                    ?.let { return@tools it }
                val id = eventId.toLongOrNull()
                    ?: return@tools ToolResult.Err("Некорректный event_id: $eventId")
                val result = CalendarRepository.deleteEvent(appContext, id)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            mediaControl = { action ->
                SystemApiToolGate.ensure(appContext, systemPrefs, SystemApiKind.MEDIA)
                    ?.let { return@tools it }
                val result = MediaVolumeController.mediaControl(appContext, action)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            setVolume = { stream, level ->
                SystemApiToolGate.ensure(appContext, systemPrefs, SystemApiKind.MEDIA)
                    ?.let { return@tools it }
                val result = MediaVolumeController.setVolume(appContext, stream, level)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
        )
        val appFunctionTools = AppFunctionsTools.tools(
            listAppFunctions = { AppFunctionsAgentSupport.list(appContext, systemPrefs) },
            executeAppFunction = { pkg, functionId, params ->
                AppFunctionsAgentSupport.execute(appContext, systemPrefs, pkg, functionId, params)
            },
        )
        val mcpExecutor = McpToolExecutor(app.mcpServerStore)
        val mcpTools = McpToolBridge.buildTools(app.mcpServerStore.list(), mcpExecutor.invoker)
        val bridge = app.voxTasksAgentBridge
        val voxTasksTools = VoxTasksTools.tools(
            create = { title, description, project, start, end, deadline ->
                bridge.create(title, description, project, start, end, deadline)
            },
            list = { project, includeCompleted, query, dueFilter ->
                bridge.list(project, includeCompleted, query, dueFilter)
            },
            update = { idOrTitle, title, description, project, start, end, deadline, completed ->
                bridge.update(
                    idOrTitle,
                    title,
                    description,
                    project,
                    start,
                    end,
                    deadline,
                    completed,
                )
            },
            delete = { idOrTitle -> bridge.delete(idOrTitle) },
            deleteBoundProject = bridge::deleteBoundProject,
            projects = { action, name, newName -> bridge.projects(action, name, newName) },
            share = { target, channel ->
                val shared = bridge.shareText(target)
                    ?: return@tools ToolResult.Err("Не найдено задач для шеринга: $target")
                VoxTasksAgentBridge.shareIntent(
                    context = appContext,
                    text = shared.first,
                    channel = channel,
                    defaultApps = app.defaultAppsStore,
                )
            },
        )
        val notesBridge = app.voxNotesAgentBridge
        val voxNotesTools = VoxNotesTools.tools(
            create = { title, content, notebook, preserve ->
                notesBridge.create(title, content, notebook, preserve)
            },
            list = { notebook, query -> notesBridge.list(notebook, query) },
            open = { idOrTitle -> notesBridge.open(idOrTitle) },
            read = { idOrTitle, mode, paragraphIndex, endIndex ->
                notesBridge.read(idOrTitle, mode, paragraphIndex, endIndex)
            },
            navigate = { target, paragraphIndex, query ->
                notesBridge.navigate(target, paragraphIndex, query)
            },
            search = { query, idOrTitle, notebook ->
                notesBridge.search(query, idOrTitle, notebook)
            },
            edit = { idOrTitle, operation, text, targetFragment, paragraphIndex, preserve ->
                notesBridge.edit(
                    idOrTitle,
                    operation,
                    text,
                    targetFragment,
                    paragraphIndex,
                    preserve,
                )
            },
            delete = { idOrTitle -> notesBridge.delete(idOrTitle) },
            deleteBoundNotebook = notesBridge::deleteBoundNotebook,
            notebooks = { action, name, newName ->
                notesBridge.notebooks(action, name, newName)
            },
            share = { idOrTitle, format, channel ->
                val note = notesBridge.shareNote(idOrTitle)
                    ?: return@tools ToolResult.Err("Заметка не найдена: $idOrTitle")
                VoxNotesAgentBridge.shareIntent(
                    context = appContext,
                    note = note,
                    format = format,
                    channel = channel,
                    defaultApps = app.defaultAppsStore,
                )
            },
        )
        val merged = SystemApiTools.mergeRegistry(
            registry,
            systemApiTools,
            appFunctionTools + mcpTools + voxTasksTools + voxNotesTools,
        )
        return AgentOrchestrator(
            llm = llm,
            registry = merged,
            memoryFactsProvider = { memory.memoryFactsForPrompt() },
            defaultAppsProvider = {
                val installed = InstalledAppsCatalog.fromContext(app).installedPackageNames()
                app.defaultAppsStore.promptEntries(installed) { category ->
                    app.getString(category.labelRes)
                }
            },
            accessibilityAvailableProvider = { VoxAccessibilityService.instance != null },
            agentLocaleProvider = {
                ru.vox.assistant.i18n.VoxLocale.agentLocale(app)
            },
            screenSnapshotProvider = {
                VoxAccessibilityService.instance?.currentScreenJson()
            },
            visionFallbackEnabledProvider = {
                app.settingsStore.loadVisionSettings().enabled
            },
            sensitiveCallPreparer = { toolName, arguments, defaultSummary ->
                when (toolName) {
                    VoxTasksTools.PROJECTS -> prepareCollectionDeletion(
                        arguments,
                        "проект",
                    ) { name ->
                        bridge.resolveProject(name)?.let { it.id to it.name }
                    }
                    VoxNotesTools.NOTEBOOKS -> prepareCollectionDeletion(
                        arguments,
                        "блокнот",
                    ) { name ->
                        notesBridge.resolveNotebook(name)?.let { it.id to it.name }
                    }
                    BuiltinTools.FORGET_FACT ->
                        ru.vox.assistant.ui.assistant.prepareFactDeletion(arguments, memory)
                    BuiltinTools.DELETE_PLAN_TASK ->
                        runtime.actionTransparency
                            ?.prepareDeleteConfirmation(arguments, defaultSummary)
                            ?: ru.vox.core.agent.SensitiveCallPrep.Fail("План недоступен.")
                    else -> ru.vox.core.agent.SensitiveCallPrep.Passthrough
                }
            },
            sessionContextPromptProvider = {
                runtime.alarmContext.promptBlock(
                    localeRu = VoxLocale.agentLocale(app) == AgentLocale.RU,
                )
            },
            appUiMapPromptProvider = {
                val pkg = VoxAccessibilityService.instance?.lastSnapshotPackage()
                if (pkg.isNullOrBlank()) {
                    null
                } else {
                    val current = ru.vox.assistant.data.actionmemory.AppPackageVersions
                        .installedVersionCodeOrNull(app, pkg)
                    val summary = app.appUiMapStore.promptSummaryFor(pkg, current)
                    if (summary != null) {
                        summary
                    } else {
                        val localeIsRu = ru.vox.assistant.i18n.VoxLocale.agentLocale(app) ==
                            ru.vox.core.agent.AgentLocale.RU
                        app.appUiMapStore.outdatedHintFor(pkg, current, localeIsRu)
                    }
                }
            },
        )
    }

    override fun currentScreenJson(): String? =
        VoxAccessibilityService.instance?.currentScreenJson()
}

private fun toggleResultExtra(
    verified: ToggleSetPolicy.Result,
): Map<String, kotlinx.serialization.json.JsonElement> = buildMap {
    put("before", verified.before?.let { JsonPrimitive(it) } ?: JsonNull)
    put("after", verified.after?.let { JsonPrimitive(it) } ?: JsonNull)
    put("desired", JsonPrimitive(verified.desired))
    put("verified", JsonPrimitive(verified.verified))
    put("clicked", JsonPrimitive(verified.clicked))
}

private fun alarmDevice(
    service: VoxAccessibilityService,
    context: Context,
    tracker: ru.vox.core.agent.ActionExecutionTracker?,
    clockPackage: String? = null,
): AlarmGoalTurnGate.Device = object : AlarmGoalTurnGate.Device {
    private val excluded = mutableSetOf<Int>()

    override suspend fun read() = service.currentDistilledNodes()

    override suspend fun isClockForeground(): Boolean {
        val pkg = service.lastSnapshotPackage()
        return ru.vox.assistant.device.AlarmClockUiClassifier.isLikelyClockPackage(pkg) ||
            (clockPackage != null && pkg.equals(clockPackage, ignoreCase = true))
    }

    override suspend fun openAlarmList(): Boolean {
        val launched = ru.vox.assistant.device.AlarmClockActions.showAlarms(context, clockPackage)
        if (!launched.ok) return false
        ru.vox.assistant.device.AlarmClockPostLaunch.awaitClockOrTimeout(
            readScreen = {
                val json = service.currentScreenJson()
                ru.vox.assistant.device.AlarmClockPostLaunch.ScreenRead(
                    service.lastSnapshotPackage(),
                    json,
                )
            },
            knownClockPackages = ru.vox.assistant.device.AlarmClockUiClassifier.knownClockPackages +
                listOfNotNull(clockPackage),
        )
        return true
    }

    override suspend fun scroll(down: Boolean): Boolean = ScrollTargetPolicy.scrollWithTabGuard(
        direction = if (down) {
            ScrollTargetPolicy.Direction.DOWN
        } else {
            ScrollTargetPolicy.Direction.UP
        },
        excludedIds = excluded,
        readNodes = { service.currentDistilledNodes() },
        scrollNode = { id, d ->
            val result = service.performVerticalScroll(id, d)
            result.ok to result.method
        },
        clickNode = { id -> service.performSemanticClick(id) },
        settle = { settle() },
        log = { line -> VoxDebugLog.i("A11y", line) },
    ).ok

    override suspend fun click(node: ScreenDistiller.DistilledNode, label: String): Boolean =
        service.performSemanticClick(
            node.id,
            highlightLabel = label,
            toggleOnly = ToggleSetPolicy.isToggleLike(node),
        )

    override suspend fun settle() {
        NavigationToolSupport.settleAndCapture(service, ScreenSettleMode.NORMAL, tracker)
    }

    override fun shouldAbort(): Boolean = NavigationToolSupport.shouldAbort(tracker)

    override fun occludingWindows() = service.occludingWindowBounds()

    override fun log(line: String) = VoxDebugLog.i("A11y", line)
}

/**
 * End-of-turn alarm list verification. Returns the reply and whether Plan may
 * mark COMPLETED. Failed goals get one idempotent set_toggle recovery.
 */
internal suspend fun AssistRuntime.applyAlarmGoalGate(
    context: Context,
    toolsUsed: List<String>,
    proposedReply: String,
    proposedMarkCompleted: Boolean,
    clockPackage: String? = null,
): Pair<String, Boolean> {
    val goals = alarmContext.currentGoals()
    val service = VoxAccessibilityService.instance
    val acted = AlarmGoalGatePolicy.shouldEvaluate(toolsUsed, proposedReply)
    if (goals.isEmpty() || service == null || !acted) {
        alarmContext.finishTask(null)
        return proposedReply to proposedMarkCompleted
    }
    val localeRu = VoxLocale.agentLocale(context) == AgentLocale.RU
    val device =
        alarmDevice(service, context, actionTransparency?.tracker, clockPackage)
    val decision = AlarmGoalTurnGate.run(goals, device, toggleFlapGuard, localeRu)
    alarmContext.finishTask(decision.verification)
    val verified = decision.spokenOverride ?: proposedReply
    val mixed = toolsUsed.any { it !in ALARM_GATE_TOOLS && it !in ALARM_GATE_NEUTRAL_TOOLS }
    val reply = if (mixed && decision.markCompleted) "$verified. $proposedReply" else verified
    return reply to (proposedMarkCompleted && decision.markCompleted)
}

private val ALARM_GATE_NEUTRAL_TOOLS = setOf(
    BuiltinTools.UPDATE_PROGRESS,
    BuiltinTools.WAIT_FOR,
    BuiltinTools.GET_CURRENT_TIME,
    BuiltinTools.ANALYZE_SCREEN_VISION,
)

private val ALARM_GATE_TOOLS = setOf(
    BuiltinTools.SET_ALARM,
    BuiltinTools.UI_ACTION,
    BuiltinTools.OPEN_APP,
    BuiltinTools.READ_SCREEN,
    "action_memory_replay",
)

/**
 * After a gated Telegram Send click: GoalAchieved, or unconfirmed (records the
 * resume guard so a second adapter/`ui_action` Send cannot fire blindly).
 */
internal suspend fun AssistRuntime.settleTelegramUiSendClick(
    telegram: TelegramAdapter,
    turn: AssistRuntime.TelegramTurn?,
    sendClickSucceeded: Boolean,
): ToolResult? {
    val decision = TelegramUiSendDecision.afterGuardedSendClick(
        sendClickSucceeded = sendClickSucceeded,
        chat = turn?.pendingChat,
        text = turn?.pendingText,
        beforeMessageCount = turn?.beforeMessageCount ?: 0,
        sendStartedAt = turn?.sendStartedAt,
        planTaskId = actionTransparency?.activePlanTaskId(),
        verifyConfirmed = { messageText, beforeCount, started ->
            telegram.verifyUiPathSend(
                messageText = messageText,
                beforeCount = beforeCount,
                sendStartedAt = started,
            )
        },
    )
    return when (decision) {
        is TelegramUiSendDecision.Outcome.Achieved -> {
            turn?.receipts?.remember(
                actionTransparency?.activePlanTaskId(),
                turn.pendingChat.orEmpty(),
                turn.pendingText.orEmpty(),
            )
            turn?.clearPendingHandoff()
            actionTransparency?.persistUnconfirmedTelegramSends()
            decision.result
        }
        is TelegramUiSendDecision.Outcome.Unconfirmed -> {
            actionTransparency?.persistUnconfirmedTelegramSends()
            decision.result
        }
        TelegramUiSendDecision.Outcome.NotApplicable -> null
    }
}

internal fun isScrollAction(action: String?, direction: String?): Boolean {
    val a = action?.lowercase().orEmpty()
    if (a in setOf("scroll", "scroll_down", "scroll_up", "scroll_forward", "scroll_backward")) {
        return true
    }
    val d = direction?.lowercase().orEmpty()
    return d in setOf("down", "up", "forward", "backward", "scroll")
}

internal fun isScrollBackward(action: String?, direction: String?): Boolean {
    val a = action?.lowercase().orEmpty()
    if (a in setOf("scroll_up", "scroll_backward")) return true
    val d = direction?.lowercase().orEmpty()
    return d in setOf("up", "backward")
}
