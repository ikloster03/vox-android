package ru.vox.assistant.ui.test

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings.Secure
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.vox.assistant.BuildConfig
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.appfunctions.AppFunctionsAgentSupport
import ru.vox.assistant.appfunctions.AppFunctionsCatalog
import ru.vox.assistant.appfunctions.AppFunctionsStatus
import ru.vox.assistant.data.ChatMemoryStore
import ru.vox.assistant.data.LlmFactory
import ru.vox.assistant.data.defaultapps.DefaultAppCategory
import ru.vox.assistant.data.models.SttEngineResolver
import ru.vox.assistant.data.models.TinyAsrModelPack
import ru.vox.assistant.data.systemapi.SystemApiKind
import ru.vox.assistant.data.systemapi.SystemApiStatusResolver
import ru.vox.assistant.data.systemapi.SystemApiToolGate
import ru.vox.assistant.device.AppLauncher
import ru.vox.assistant.device.CalendarRepository
import ru.vox.assistant.device.CallLogRepository
import ru.vox.assistant.device.ContactCaller
import ru.vox.assistant.device.ContactsRepository
import ru.vox.assistant.device.MediaVolumeController
import ru.vox.assistant.device.NotesCreator
import ru.vox.assistant.device.SmsRepository
import ru.vox.assistant.device.TelegramCaller
import ru.vox.assistant.device.WeatherProvider
import ru.vox.assistant.diagnostics.MemoryContextDump
import ru.vox.assistant.i18n.VoxLocale
import ru.vox.assistant.mcp.McpToolBridge
import ru.vox.assistant.mcp.McpToolExecutor
import ru.vox.assistant.ui.assistant.ActionTransparencyCoordinator
import ru.vox.assistant.ui.assistant.AssistRuntime
import ru.vox.assistant.ui.assistant.DefaultAssistRuntimeHost
import ru.vox.assistant.ui.settings.SettingsChrome
import ru.vox.assistant.ui.settings.SettingsGroupCard
import ru.vox.core.agent.AgentOrchestrator
import ru.vox.core.agent.AppFunctionsTools
import ru.vox.core.agent.BuiltinTools
import ru.vox.core.agent.SystemApiTools
import ru.vox.core.agent.ToolResult
import ru.vox.core.audio.SttListener
import ru.vox.core.data.storage.runCatchingExceptCancel
import ru.vox.core.debug.DiagnosticReport
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.TelegramAdapter
import ru.vox.feature.a11y.TelegramRecipientGate
import ru.vox.feature.a11y.VoxAccessibilityService

@Composable
fun CommandTestScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val app = context.applicationContext as VoxApp

    var input by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var logPreview by remember { mutableStateOf(VoxDebugLog.formatLines()) }
    var logStatus by remember { mutableStateOf("") }
    var logsExpanded by remember { mutableStateOf(true) }

    val stt = remember {
        DefaultAssistRuntimeHost(app).createStt(context.applicationContext)
    }
    var sttPending by remember { mutableStateOf(false) }
    fun releaseMic() {
        stt.stopListening()
        if (sttPending) {
            sttPending = false
            busy = false
            output = ""
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && sttPending) releaseMic()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stt.destroy()
        }
    }

    fun refreshLogPreview() {
        logPreview = VoxDebugLog.formatLines()
    }

    fun transparency() = AssistRuntime.actionTransparency ?: app.actionTransparency

    fun buildOrchestrator(): AgentOrchestrator {
        val config = app.settingsStore.loadConfig()
        val llm = LlmFactory.create(context, config)
        val telegram = TelegramAdapter(context)
        val memory = app.chatMemoryStore
        val coord = transparency()
        val registry = BuiltinTools.defaultRegistry(
            openApp = { pkg ->
                val query = pkg.trim()
                val preLabel = ru.vox.assistant.data.actionmemory.AppPackageVersions
                    .appLabel(context, query)
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                val spokenName = preLabel
                    ?: query.takeUnless { it.contains('.') && !it.contains(' ') }
                    ?: "приложение"
                coord.noteToolStep(
                    toolName = BuiltinTools.OPEN_APP,
                    argsJson = """{"package":"$query","display":"${preLabel ?: spokenName}"}""",
                    spokenOverride = ru.vox.core.agent.ActionStepSpeechFormatter.openApp(
                        spokenName,
                    ),
                )
                val result = AppLauncher.open(context, query)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            sendTelegram = { chat, text ->
                coord.noteToolStep(
                    BuiltinTools.SEND_TELEGRAM_MESSAGE,
                    """{"chat":"$chat","text":"$text"}""",
                )
                val result = telegram.sendMessage(chat, text)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            uiAction = { args ->
                val service = VoxAccessibilityService.instance
                    ?: return@defaultRegistry ToolResult.Err(
                        ru.vox.feature.a11y.AccessibilityServiceMessages.DISCONNECTED,
                    )
                val action = Regex("\"action\"\\s*:\\s*\"(\\w+)\"").find(args)?.groupValues?.get(1)
                val node = Regex(
                    "\"node\"\\s*:\\s*(\\d+)",
                ).find(args)?.groupValues?.get(1)?.toIntOrNull()
                val text = Regex("\"text\"\\s*:\\s*\"([^\"]*)\"").find(args)?.groupValues?.get(1)
                val nodes = service.currentDistilledNodes()
                val matchedNode = node?.let { id -> nodes.firstOrNull { it.id == id } }
                val guardedAction = when (action) {
                    "click" -> TelegramRecipientGate.Action.CLICK_SEND
                    "set_text" -> TelegramRecipientGate.Action.SET_TEXT
                    else -> null
                }
                if (guardedAction != null) {
                    val gate = TelegramRecipientGate.beforeTypeOrSend(
                        nodes,
                        service.lastSnapshotPackage(),
                        emptyList(),
                        matchedNode,
                        guardedAction,
                    )
                    if (!gate.allowed) {
                        return@defaultRegistry ToolResult.Err(
                            gate.abortMessage ?: TelegramAdapter.MSG_RECIPIENT_REQUIRED,
                        )
                    }
                }
                if (action in setOf("click", "tap", "tap_node") &&
                    node != null &&
                    matchedNode == null
                ) {
                    return@defaultRegistry ToolResult.Err(
                        "node $node not found — call read_screen again",
                    )
                }
                val nodeLabel = matchedNode?.text?.takeIf { it.isNotBlank() }
                    ?: matchedNode?.desc?.takeIf { it.isNotBlank() }
                val spoken = when (action) {
                    "click", "tap", "tap_node" ->
                        ru.vox.core.agent.ActionStepSpeechFormatter.clickElement(nodeLabel)
                    "set_text", "input_text", "type" ->
                        ru.vox.core.agent.ActionStepSpeechFormatter.enterText(text)
                    "scroll", "scroll_down", "scroll_up", "scroll_forward", "scroll_backward" ->
                        ru.vox.core.agent.ActionStepSpeechFormatter.scroll()
                    "navigate_back", "back" -> ru.vox.core.agent.ActionStepSpeechFormatter.goBack()
                    else -> null
                }
                coord.noteToolStep(
                    toolName = BuiltinTools.UI_ACTION,
                    argsJson = args,
                    spokenOverride = spoken,
                )
                when (action) {
                    "click" -> {
                        val id = node ?: return@defaultRegistry ToolResult.Err("node required")
                        if (service.performSemanticClick(id)) {
                            ToolResult.Ok(
                                spoken
                                    ?: ru.vox.core.agent.ActionStepSpeechFormatter.clickElement(
                                        nodeLabel,
                                    ),
                            )
                        } else {
                            ToolResult.Err("click failed")
                        }
                    }
                    "set_text" -> {
                        val id = node ?: return@defaultRegistry ToolResult.Err("node required")
                        if (service.performSetText(id, text.orEmpty())) {
                            ToolResult.Ok(
                                spoken
                                    ?: ru.vox.core.agent.ActionStepSpeechFormatter.enterText(text),
                            )
                        } else {
                            ToolResult.Err("set_text failed")
                        }
                    }
                    "scroll", "scroll_down", "scroll_up", "scroll_forward", "scroll_backward" -> {
                        val backward = action == "scroll_up" || action == "scroll_backward"
                        val dir = if (backward) {
                            ru.vox.feature.a11y.ScrollTargetPolicy.Direction.UP
                        } else {
                            ru.vox.feature.a11y.ScrollTargetPolicy.Direction.DOWN
                        }
                        if (node != null) {
                            val ok = service.performVerticalScroll(node, down = !backward).ok
                            if (ok) {
                                ToolResult.Ok(
                                    spoken ?: ru.vox.core.agent.ActionStepSpeechFormatter.scroll(),
                                )
                            } else {
                                ToolResult.Err("scroll failed")
                            }
                        } else {
                            val guarded = ru.vox.feature.a11y.ScrollTargetPolicy.scrollWithTabGuard(
                                direction = dir,
                                readNodes = { service.currentDistilledNodes() },
                                scrollNode = { id, down ->
                                    val result = service.performVerticalScroll(id, down)
                                    result.ok to result.method
                                },
                                clickNode = { id -> service.performSemanticClick(id) },
                                log = { line ->
                                    ru.vox.core.debug.VoxDebugLog.i("A11y", line)
                                },
                            )
                            if (guarded.ok) {
                                ToolResult.Ok(
                                    spoken ?: ru.vox.core.agent.ActionStepSpeechFormatter.scroll(),
                                )
                            } else {
                                ToolResult.Err(
                                    guarded.message ?: "scroll failed: no scrollable node",
                                )
                            }
                        }
                    }
                    "navigate_back", "back" -> {
                        if (service.performGlobalBack()) {
                            ToolResult.Ok(
                                spoken ?: ru.vox.core.agent.ActionStepSpeechFormatter.goBack(),
                            )
                        } else {
                            ToolResult.Err("navigate_back failed")
                        }
                    }
                    else -> ToolResult.Err("Unknown action: $action")
                }
            },
            readScreen = { ctx ->
                coord.noteToolStep(BuiltinTools.READ_SCREEN, "{}")
                val service = VoxAccessibilityService.instance
                    ?: return@defaultRegistry ToolResult.Err(
                        ru.vox.feature.a11y.AccessibilityServiceMessages.DISCONNECTED,
                    )
                val json = service.currentScreenJson()
                    .ifBlank { ctx.screenJson ?: "[]" }
                ToolResult.Ok(json)
            },
            setAlarm = { hour, minute, message ->
                val locale = ru.vox.assistant.i18n.VoxLocale.agentLocale(app)
                val service = VoxAccessibilityService.instance
                val clocksDefault = app.defaultAppsStore
                    .get(DefaultAppCategory.CLOCKS)
                    ?.packageName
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
                            context = context,
                            hour = hour,
                            minute = minute,
                            message = message,
                            skipUi = true,
                        )
                    },
                )
            },
            setTimer = { lengthSeconds, message ->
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
                            context = context,
                            lengthSeconds = lengthSeconds,
                            message = message,
                            skipUi = true,
                        )
                    },
                )
            },
            callContact = { nameOrNumber ->
                val result = ContactCaller.call(context, nameOrNumber)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            callTelegram = { nameOrNumber ->
                val result = TelegramCaller.call(
                    context,
                    nameOrNumber,
                    memoryFacts = memory.memoryFactsForPrompt(),
                )
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            getWeather = { city ->
                WeatherProvider(context).getWeather(city)
            },
            rememberFact = { text ->
                val fact = memory.addFact(text)
                ToolResult.Ok("Запомнил: ${fact.text}")
            },
            forgetFact = { query ->
                if (ru.vox.assistant.ui.assistant.deleteBoundFact(memory, query)) {
                    ToolResult.Ok("Забыл факт.")
                } else {
                    ToolResult.Err("Факт не найден.")
                }
            },
            createNote = { title, body ->
                coord.noteToolStep(
                    BuiltinTools.CREATE_NOTE,
                    """{"title":"${title.orEmpty()}","body":"$body"}""",
                )
                val notesDefault = app.defaultAppsStore
                    .get(ru.vox.assistant.data.defaultapps.DefaultAppCategory.NOTES)
                    ?.packageName
                val result = NotesCreator.create(
                    context,
                    title,
                    body,
                    preferredPackageName = notesDefault,
                )
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            listPlanTasks = {
                AssistRuntime.actionTransparency?.listPlanTasks()
                    ?: ToolResult.Ok(app.planRepository.formatListForTool())
            },
            addPlanTask = { title, details, note ->
                AssistRuntime.actionTransparency?.addPlanTask(title, details, note)
                    ?: run {
                        when (
                            val task = app.planRepository.addAsync(title, details, note)
                        ) {
                            is ru.vox.assistant.data.PlanMutationResult.Ok ->
                                ToolResult.Ok("Добавил задачу в план: ${task.value.title}")
                            else ->
                                ToolResult.Err("Не удалось сохранить задачу в план.")
                        }
                    }
            },
            editPlanTask = { idOrTitle, title, details, note ->
                AssistRuntime.actionTransparency?.editPlanTask(idOrTitle, title, details, note)
                    ?: ToolResult.Err("План недоступен.")
            },
            deletePlanTask = { idOrTitle, confirmedTitle, confirmedDetails ->
                AssistRuntime.actionTransparency?.deletePlanTask(
                    idOrTitle,
                    confirmedTitle,
                    confirmedDetails,
                ) ?: ToolResult.Err("План недоступен.")
            },
            pauseCurrentTask = {
                AssistRuntime.actionTransparency?.pauseCurrentTask(cancel = false)
                    ?: ToolResult.Ok("Поставил текущую задачу на паузу.")
            },
            getLastAction = {
                AssistRuntime.actionTransparency?.getLastAction()
                    ?: ToolResult.Ok("Последний шаг неизвестен.")
            },
            resumePlanTask = { idOrTitle ->
                AssistRuntime.actionTransparency?.resumePlanTask(idOrTitle)
                    ?: ToolResult.Err("План недоступен.")
            },
        )
        val systemPrefs = app.systemApiPreferences
        val systemApiTools = SystemApiTools.tools(
            searchContacts = { query ->
                SystemApiToolGate.ensure(context, systemPrefs, SystemApiKind.CONTACTS)
                    ?.let { return@tools it }
                val result = ContactsRepository.search(context, query)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            createContact = { name, phone, email ->
                SystemApiToolGate.ensure(context, systemPrefs, SystemApiKind.CONTACTS)
                    ?.let { return@tools it }
                val result = ContactsRepository.create(context, name, phone, email)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            callPhone = { phone ->
                SystemApiToolGate.ensure(context, systemPrefs, SystemApiKind.CALLS)
                    ?.let { return@tools it }
                val result = ContactCaller.call(context, phone)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            getCallLog = { limit ->
                SystemApiToolGate.ensure(context, systemPrefs, SystemApiKind.CALLS)
                    ?.let { return@tools it }
                val result = CallLogRepository.getCallLog(context, limit ?: 20)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            readSms = { limit, sender ->
                SystemApiToolGate.ensure(context, systemPrefs, SystemApiKind.SMS)
                    ?.let { return@tools it }
                val result = SmsRepository.readSms(context, limit ?: 20, sender)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            sendSms = { phone, text ->
                SystemApiToolGate.ensure(context, systemPrefs, SystemApiKind.SMS)
                    ?.let { return@tools it }
                val result = SmsRepository.sendSms(context, phone, text)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            listCalendarEvents = { from, to, limit ->
                SystemApiToolGate.ensure(context, systemPrefs, SystemApiKind.CALENDAR)
                    ?.let { return@tools it }
                val result = CalendarRepository.listEvents(
                    context,
                    fromIso = from,
                    toIso = to,
                    limit = limit ?: 20,
                )
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            createCalendarEvent = { title, start, end, description, location ->
                SystemApiToolGate.ensure(context, systemPrefs, SystemApiKind.CALENDAR)
                    ?.let { return@tools it }
                val result = CalendarRepository.createEvent(
                    context,
                    title = title,
                    startIso = start,
                    endIso = end,
                    description = description,
                    location = location,
                )
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            deleteCalendarEvent = { eventId ->
                SystemApiToolGate.ensure(context, systemPrefs, SystemApiKind.CALENDAR)
                    ?.let { return@tools it }
                val id = eventId.toLongOrNull()
                    ?: return@tools ToolResult.Err("Некорректный event_id: $eventId")
                val result = CalendarRepository.deleteEvent(context, id)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            mediaControl = { action ->
                SystemApiToolGate.ensure(context, systemPrefs, SystemApiKind.MEDIA)
                    ?.let { return@tools it }
                val result = MediaVolumeController.mediaControl(context, action)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            setVolume = { stream, level ->
                SystemApiToolGate.ensure(context, systemPrefs, SystemApiKind.MEDIA)
                    ?.let { return@tools it }
                val result = MediaVolumeController.setVolume(context, stream, level)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
        )
        val appFunctionTools = AppFunctionsTools.tools(
            listAppFunctions = { AppFunctionsAgentSupport.list(context, systemPrefs) },
            executeAppFunction = { pkg, functionId, params ->
                AppFunctionsAgentSupport.execute(context, systemPrefs, pkg, functionId, params)
            },
        )
        val mcpExecutor = McpToolExecutor(app.mcpServerStore)
        val mcpTools = McpToolBridge.buildTools(app.mcpServerStore.list(), mcpExecutor.invoker)
        val merged = SystemApiTools.mergeRegistry(
            registry,
            systemApiTools,
            appFunctionTools + mcpTools,
        )
        return AgentOrchestrator(
            llm = llm,
            registry = merged,
            memoryFactsProvider = { memory.memoryFactsForPrompt() },
            defaultAppsProvider = {
                val installed = ru.vox.assistant.device.InstalledAppsCatalog
                    .fromContext(app)
                    .installedPackageNames()
                app.defaultAppsStore.promptEntries(installed) { category ->
                    app.getString(category.labelRes)
                }
            },
            accessibilityAvailableProvider = { VoxAccessibilityService.instance != null },
            agentLocaleProvider = {
                ru.vox.assistant.i18n.VoxLocale.agentLocale(app)
            },
            sensitiveCallPreparer = { toolName, arguments, defaultSummary ->
                when (toolName) {
                    BuiltinTools.FORGET_FACT ->
                        ru.vox.assistant.ui.assistant.prepareFactDeletion(arguments, memory)
                    BuiltinTools.DELETE_PLAN_TASK ->
                        AssistRuntime.actionTransparency
                            ?.prepareDeleteConfirmation(arguments, defaultSummary)
                            ?: ru.vox.core.agent.SensitiveCallPrep.Fail("План недоступен.")
                    else -> ru.vox.core.agent.SensitiveCallPrep.Passthrough
                }
            },
        )
    }

    fun buildMemoryContextDump(): String {
        val memory = app.chatMemoryStore
        val facts = memory.facts.value.map { fact ->
            MemoryContextDump.FactRow(
                source = fact.source.name,
                category = fact.category.name,
                text = fact.text,
            )
        }
        val recipes = app.actionMemoryStore.list().map { recipe ->
            MemoryContextDump.RecipeRow(
                title = recipe.title,
                intentKey = recipe.intentKey,
                packageName = recipe.packageName,
                stepCount = recipe.steps.size,
                successCount = recipe.successCount,
                failCount = recipe.failCount,
                enabled = recipe.enabled,
            )
        }
        val defaults = DefaultAppCategory.entries.mapNotNull { category ->
            val selection = app.defaultAppsStore.get(category) ?: return@mapNotNull null
            MemoryContextDump.DefaultAppRow(
                categoryId = category.id,
                categoryLabel = context.getString(category.labelRes),
                packageName = selection.packageName,
                appLabel = selection.appLabel,
            )
        }
        val systemApis = SystemApiKind.entries.map { kind ->
            val enabled = app.systemApiPreferences.isEnabled(kind)
            val status = SystemApiStatusResolver.resolve(
                kind = kind,
                enabled = enabled,
                permissionGranted = SystemApiToolGate.isGranted(context, kind),
                unavailable = SystemApiToolGate.isUnavailable(context, kind),
            )
            MemoryContextDump.SystemApiRow(
                id = kind.id,
                label = kind.displayName,
                enabled = enabled,
                status = status.name.lowercase(),
            )
        }
        val appFunctionsSnapshot = AppFunctionsCatalog.scan(context)
        val appFunctionsStatus = AppFunctionsStatus.resolve(
            enabled = app.systemApiPreferences.isEnabled(SystemApiKind.APP_FUNCTIONS),
            sdkInt = appFunctionsSnapshot.sdkInt,
            managerAvailable = appFunctionsSnapshot.managerAvailable,
            permissionGranted = appFunctionsSnapshot.permissionGranted,
        )
        val mcpServers = app.mcpServerStore.diagnosticRows().map { row ->
            MemoryContextDump.McpServerRow(
                name = row.name,
                host = row.host,
                status = row.status,
                toolCount = row.toolCount,
            )
        }
        val turns = memory.messages.value
        val recent = turns.takeLast(MemoryContextDump.DEFAULT_RECENT_TURNS).map { turn ->
            MemoryContextDump.ChatTurnRow(role = turn.role, text = turn.text)
        }
        return MemoryContextDump.format(
            MemoryContextDump.Snapshot(
                facts = facts,
                recipes = recipes,
                defaultApps = defaults,
                systemApis = systemApis,
                mcpServers = mcpServers,
                appFunctions = MemoryContextDump.AppFunctionsDump(
                    status = appFunctionsStatus.name.lowercase(),
                    sdkInt = appFunctionsSnapshot.sdkInt,
                    managerAvailable = appFunctionsSnapshot.managerAvailable,
                    permissionGranted = appFunctionsSnapshot.permissionGranted,
                    packages = appFunctionsSnapshot.apps.map { it.packageName },
                ),
                chatTurnCount = turns.size,
                llmContextWindow = ChatMemoryStore.DEFAULT_CONTEXT_WINDOW,
                recentTurns = recent,
            ),
        )
    }

    fun buildDiagnosticText(): String {
        val config = app.settingsStore.loadConfig()
        val onDeviceStore = app.onDeviceModelStore
        val engine = ru.vox.assistant.data.LlmFactory.sharedEngineOrNull()
        // Only kind/model — never apiKey / extraHeaders / HF token.
        val header = DiagnosticReport.format(
            DiagnosticReport.Header(
                versionName = BuildConfig.VERSION_NAME,
                versionCode = BuildConfig.VERSION_CODE,
                androidRelease = Build.VERSION.RELEASE.orEmpty(),
                sdkInt = Build.VERSION.SDK_INT,
                manufacturer = Build.MANUFACTURER.orEmpty(),
                model = Build.MODEL.orEmpty(),
                digitalAssistant = readAssistantComponent(context),
                accessibilityEnabled = isAccessibilityListedInSettings(context) ||
                    VoxAccessibilityService.instance != null,
                accessibilityServiceActive = VoxAccessibilityService.instance != null,
                micPermissionGranted = hasMicPermission(context),
                sttProvider = SttEngineResolver.diagnosticsStt(
                    app.modelPreferences,
                    app.modelStorage,
                ),
                downloadedSttModels = TinyAsrModelPack.downloadedSttCount(app.modelStorage),
                llmProvider = "${config.kind}/${config.model}",
                onDeviceLlm = DiagnosticReport.OnDeviceLlmStatus(
                    executionMode = config.executionMode.name,
                    engineId = engine?.engineId
                        ?: ru.vox.assistant.data.ondevice.MediaPipeOnDeviceLlmEngine.ENGINE_ID,
                    activeModelId = onDeviceStore.activeModelId,
                    downloadedCount = onDeviceStore.downloadedCount(),
                    lastError = engine?.lastError,
                    lastLatencyMs = engine?.lastLatencyMs,
                ),
                lastCrashSection = ru.vox.core.debug.LastCrashStore.formatSection(),
            ),
        )
        return buildString {
            append(header)
            if (!header.endsWith("\n")) appendLine()
            appendLine()
            append(buildMemoryContextDump())
        }
    }

    suspend fun executeTrackedCommand(text: String): String {
        val trimmed = text.trim()
        val coord = transparency()
        when (val begun = coord.beginUserTask(trimmed)) {
            is ActionTransparencyCoordinator.BeginUserTaskResult.ResumeBlocked -> {
                return begun.notice
            }
            else -> Unit
        }
        return try {
            val screen = VoxAccessibilityService.instance?.currentScreenJson()
            val result = buildOrchestrator().handleUserText(trimmed, screenJson = screen)
            if (!result.awaitingConfirmation && !result.awaitingClarification) {
                coord.onAgentTurnFinished(result.outcome)
            } else {
                coord.onAgentTurnFinished(ru.vox.core.agent.AgentTurnOutcome.NeedsInput)
            }
            buildString {
                appendLine("assistant: ${result.assistantText ?: "—"}")
                if (result.awaitingConfirmation) {
                    appendLine("awaiting_confirmation: ${result.confirmationSummary}")
                }
                if (result.toolOutputs.isNotEmpty()) {
                    appendLine("tools:")
                    result.toolOutputs.forEach { line -> appendLine(" - $line") }
                }
                result.error?.let { err -> appendLine("error: $err") }
                coord.consumeUserNotice()?.let { notice -> appendLine("plan: $notice") }
                appendLine()
                appendLine("screen:")
                append(screen ?: VoxAccessibilityService.instance?.lastDistilledJson ?: "[]")
            }
        } catch (t: Throwable) {
            coord.onAgentTurnFinished(ru.vox.core.agent.AgentTurnOutcome.Failed)
            throw t
        }
    }

    suspend fun runTrackedCommand(text: String): String =
        kotlinx.coroutines.withContext(ru.vox.assistant.ui.assistant.PlanTurn()) {
            executeTrackedCommand(text)
        }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(SettingsChrome.ScreenContentPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsChrome.GROUP_SPACING_DP.dp),
    ) {
        SettingsGroupCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        if (sttPending && it != input) releaseMic()
                        input = it
                    },
                    label = { Text(stringResource(R.string.test_input_hint)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Поле текстовой команды" },
                    minLines = 2,
                )

                Button(
                    onClick = {
                        if (busy || input.isBlank()) return@Button
                        busy = true
                        scope.launch {
                            output = runCatchingExceptCancel {
                                withContext(Dispatchers.IO) { runTrackedCommand(input) }
                            }.getOrElse { "Ошибка: ${it.message}" }
                            refreshLogPreview()
                            busy = false
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Выполнить текстовую команду" },
                ) {
                    Text(stringResource(R.string.test_run_text))
                }

                Button(
                    onClick = {
                        val intent = Intent(
                            context,
                            ru.vox.assistant.ui.assistant.AssistantOverlayActivity::class.java,
                        ).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(intent)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Открыть экран ассистента для проверки" },
                ) {
                    Text(stringResource(R.string.test_open_assistant_overlay))
                }

                Button(
                    onClick = {
                        output = transparency().probeOverlay()
                        refreshLogPreview()
                    },
                    enabled = !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Проверить оверлей подсветки экрана" },
                ) {
                    Text(stringResource(R.string.test_probe_action_overlay))
                }

                Button(
                    onClick = {
                        if (busy) return@Button
                        busy = true
                        sttPending = true
                        output = "Слушаю…"
                        scope.launch {
                            if (!sttPending) return@launch
                            stt.startListening(object : SttListener {
                                override fun onPartialResult(text: String) {
                                    if (!sttPending) return
                                    output = "Частично: $text"
                                    refreshLogPreview()
                                }

                                override fun onFinalResult(text: String) {
                                    if (!sttPending) return
                                    sttPending = false
                                    input = text
                                    scope.launch {
                                        output = runCatchingExceptCancel {
                                            "voice: $text\n" + withContext(Dispatchers.IO) {
                                                runTrackedCommand(text)
                                            }
                                        }.getOrElse { "Ошибка: ${it.message}" }
                                        refreshLogPreview()
                                        busy = false
                                    }
                                }

                                override fun onError(message: String) {
                                    if (!sttPending) return
                                    sttPending = false
                                    output = message
                                    refreshLogPreview()
                                    busy = false
                                }
                            })
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = "Записать и выполнить голосовую команду"
                        },
                ) {
                    Text(stringResource(R.string.test_run_voice))
                }

                Text(
                    text = stringResource(R.string.test_output),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = output.ifBlank { "—" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp)
                        .semantics {
                            contentDescription =
                                "Результат выполнения команды: ${output.ifBlank { "пусто" }}"
                        },
                )
            }
        }

        SettingsGroupCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.test_debug_logs_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics {
                        heading()
                        contentDescription = "Раздел логов отладки"
                    },
                )

                Button(
                    onClick = {
                        val report = buildDiagnosticText()
                        val clipboard =
                            context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Vox logs", report))
                        val count = VoxDebugLog.size()
                        logStatus = context.getString(R.string.test_debug_logs_copied, count)
                        refreshLogPreview()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = "Скопировать диагностические логи в буфер обмена"
                        },
                ) {
                    Text(stringResource(R.string.test_debug_logs_copy))
                }

                Button(
                    onClick = {
                        val dump = buildMemoryContextDump()
                        val clipboard =
                            context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(
                            ClipData.newPlainText("Vox memory dump", dump),
                        )
                        logStatus = context.getString(R.string.test_debug_memory_copied)
                        refreshLogPreview()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription =
                                "Скопировать дамп памяти и контекста в буфер обмена"
                        },
                ) {
                    Text(stringResource(R.string.test_debug_memory_copy))
                }

                Button(
                    onClick = {
                        val report = buildDiagnosticText()
                        val share = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Vox diagnostics")
                            putExtra(Intent.EXTRA_TEXT, report)
                        }
                        context.startActivity(
                            Intent.createChooser(
                                share,
                                context.getString(R.string.test_debug_logs_share),
                            ),
                        )
                        refreshLogPreview()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Поделиться диагностическими логами" },
                ) {
                    Text(stringResource(R.string.test_debug_logs_share))
                }

                OutlinedButton(
                    onClick = {
                        VoxDebugLog.clear()
                        logStatus = context.getString(R.string.test_debug_logs_cleared)
                        refreshLogPreview()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Очистить буфер логов отладки" },
                ) {
                    Text(stringResource(R.string.test_debug_logs_clear))
                }

                OutlinedButton(
                    onClick = {
                        logsExpanded = !logsExpanded
                        if (logsExpanded) refreshLogPreview()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = if (logsExpanded) {
                                "Свернуть превью логов"
                            } else {
                                "Развернуть превью логов"
                            }
                        },
                ) {
                    Text(
                        if (logsExpanded) {
                            stringResource(R.string.test_debug_logs_collapse)
                        } else {
                            stringResource(R.string.test_debug_logs_expand)
                        },
                    )
                }

                if (logStatus.isNotBlank()) {
                    Text(
                        text = logStatus,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.semantics { contentDescription = logStatus },
                    )
                }

                if (logsExpanded) {
                    val previewText = remember(logPreview) {
                        val lines = logPreview.lines()
                        if (lines.size <= 80) {
                            logPreview
                        } else {
                            lines.takeLast(80).joinToString("\n")
                        }
                    }
                    Text(
                        text = previewText.ifBlank {
                            stringResource(R.string.test_debug_logs_empty)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp)
                            .semantics {
                                contentDescription =
                                    "Превью логов отладки, записей: ${VoxDebugLog.size()}"
                            },
                    )
                }
            }
        }
    }
}

private fun hasMicPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

private fun isAccessibilityEnabled(context: Context): Boolean {
    if (VoxAccessibilityService.instance != null) return true
    return isAccessibilityListedInSettings(context)
}

private fun isAccessibilityListedInSettings(context: Context): Boolean {
    val enabled = Secure.getString(
        context.contentResolver,
        Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ).orEmpty()
    return enabled.contains(context.packageName, ignoreCase = true) &&
        enabled.contains("VoxAccessibilityService", ignoreCase = true)
}

private fun readAssistantComponent(context: Context): String {
    val keys = listOf("voice_interaction_service", "assistant", "voice_assistant")
    for (key in keys) {
        val value = runCatching { Secure.getString(context.contentResolver, key) }.getOrNull()
        if (!value.isNullOrBlank()) return value
    }
    return ""
}
