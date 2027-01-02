package ru.vox.assistant

import android.app.Application
import android.os.StrictMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import ru.vox.assistant.data.ActionMemoryStore
import ru.vox.assistant.data.AutoFactExtractor
import ru.vox.assistant.data.ChatMemoryStore
import ru.vox.assistant.data.DeviceDestinations
import ru.vox.assistant.data.LlmFactory
import ru.vox.assistant.data.PlanRepository
import ru.vox.assistant.data.RecipeProgress
import ru.vox.assistant.data.RecipeProgressPort
import ru.vox.assistant.data.SecureSettingsStore
import ru.vox.assistant.data.actionmemory.ActionRecipeMatcher
import ru.vox.assistant.data.actionmemory.ActionRecipeRecorder
import ru.vox.assistant.data.actionmemory.ActionRecipeReplayer
import ru.vox.assistant.data.actionmemory.AndroidActionRecipeDeviceGateway
import ru.vox.assistant.data.defaultapps.DefaultAppsStore
import ru.vox.assistant.data.explorer.AppExplorerBatchSession
import ru.vox.assistant.data.explorer.AppExplorerSession
import ru.vox.assistant.data.explorer.AppUiMapStore
import ru.vox.assistant.data.models.FileModelStorage
import ru.vox.assistant.data.models.ModelDownloadManager
import ru.vox.assistant.data.models.ModelPreferences
import ru.vox.assistant.data.models.ModelStorage
import ru.vox.assistant.data.models.NetworkGuard
import ru.vox.assistant.data.notes.VoxNotesAgentBridge
import ru.vox.assistant.data.ondevice.OnDeviceModelStore
import ru.vox.assistant.data.scenarios.ScenarioBatchFactory
import ru.vox.assistant.data.scenarios.ScenarioBatchSession
import ru.vox.assistant.data.scenarios.ScenarioRegistry
import ru.vox.assistant.data.selfcheck.AndroidSelfCheckDeps
import ru.vox.assistant.data.selfcheck.SelfCheckRunner
import ru.vox.assistant.data.selfcheck.SelfCheckSession
import ru.vox.assistant.data.systemapi.SystemApiPreferences
import ru.vox.assistant.data.tasks.VoxTasksAgentBridge
import ru.vox.assistant.device.InstalledAppsCatalog
import ru.vox.assistant.i18n.AppLocaleController
import ru.vox.assistant.i18n.LanguagePreferences
import ru.vox.assistant.mcp.McpServerStore
import ru.vox.assistant.ui.assistant.ActionTransparencyCoordinator
import ru.vox.assistant.ui.assistant.AgentSessionController
import ru.vox.assistant.ui.assistant.AssistRuntime
import ru.vox.assistant.ui.assistant.AssistantOwner
import ru.vox.assistant.ui.assistant.DefaultAssistRuntimeHost
import ru.vox.assistant.ui.assistant.OverlayStopDispatcher
import ru.vox.core.data.notes.NoteAutosave
import ru.vox.core.data.notes.VoxNotesStore
import ru.vox.core.data.scenarios.SqliteScenarioStore
import ru.vox.core.data.storage.StorageDispatchers
import ru.vox.core.data.tasks.VoxTasksStore
import ru.vox.core.debug.LastCrashStore

@dagger.hilt.android.HiltAndroidApp
class VoxApp :
    Application(),
    ru.vox.feature.a11y.AssistantServiceLifecycle {
    @javax.inject.Inject
    lateinit var owner: AssistantOwner

    val runtime get() = owner.session

    @javax.inject.Inject
    lateinit var bindings: ApplicationBindings

    internal val deviceDestinations: DeviceDestinations = deviceNavigation(this)
    lateinit var settingsStore: SecureSettingsStore
        private set
    lateinit var languagePreferences: LanguagePreferences
        private set
    lateinit var modelPreferences: ModelPreferences
        private set
    lateinit var modelStorage: ModelStorage
        private set
    lateinit var networkGuard: NetworkGuard
        private set
    lateinit var modelDownloadManager: ModelDownloadManager
        private set
    lateinit var onDeviceModelStore: OnDeviceModelStore
        private set
    lateinit var chatMemoryStore: ChatMemoryStore
        private set
    lateinit var actionMemoryStore: ActionMemoryStore
        private set
    lateinit var actionRecipeRecorder: ActionRecipeRecorder
        private set
    lateinit var planRepository: PlanRepository
        private set
    lateinit var defaultAppsStore: DefaultAppsStore
        private set
    lateinit var voxTasksStore: VoxTasksStore
        private set
    lateinit var voxTasksAgentBridge: VoxTasksAgentBridge
        private set
    val noteAutosave by lazy { NoteAutosave(voxNotesStore, applicationScope, storageDispatchers) }

    lateinit var voxNotesStore: VoxNotesStore
        private set
    lateinit var voxNotesAgentBridge: VoxNotesAgentBridge
        private set
    lateinit var systemApiPreferences: SystemApiPreferences
        private set
    lateinit var mcpServerStore: McpServerStore
        private set
    lateinit var appUiMapStore: AppUiMapStore
        private set
    lateinit var appExplorerSession: AppExplorerSession
        private set
    lateinit var appExplorerBatchSession: AppExplorerBatchSession
        private set
    lateinit var scenarioStore: SqliteScenarioStore
        private set
    lateinit var scenarioRegistry: ScenarioRegistry
        private set
    lateinit var scenarioBatchSession: ScenarioBatchSession
        private set
    lateinit var selfCheckSession: SelfCheckSession
        private set
    lateinit var applicationScope: CoroutineScope
        private set
    lateinit var autoFactExtractor: AutoFactExtractor
        private set
    val agentSession get() = checkNotNull(runtime.agentSession)
    val actionTransparency get() = checkNotNull(runtime.actionTransparency)
    lateinit var storageDispatchers: StorageDispatchers
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        // Persist crash stacks before anything else can throw during boot.
        LastCrashStore.installHandler(filesDir)
        enableDebugStrictMode()
        storageDispatchers = bindings.dispatchers
        // Application owner: process-level jobs (agent, stores, explorer, scenarios).
        applicationScope = storageDispatchers.newApplicationScope()
        languagePreferences = LanguagePreferences(this)
        AppLocaleController.applyPreference(languagePreferences.load())
        settingsStore = SecureSettingsStore(this)
        modelPreferences = ModelPreferences(this)
        modelStorage = FileModelStorage(this)
        networkGuard = bindings.network
        chatMemoryStore = bindings.chat
        actionMemoryStore = bindings.actions
        actionRecipeRecorder = ActionRecipeRecorder(actionMemoryStore)
        planRepository = bindings.plan
        defaultAppsStore = DefaultAppsStore(this)
        voxTasksStore = bindings.stores.tasks
        voxTasksAgentBridge = VoxTasksAgentBridge(voxTasksStore)
        voxNotesStore = bindings.stores.notes
        voxNotesAgentBridge = VoxNotesAgentBridge(voxNotesStore)
        scenarioStore = bindings.stores.scenarios
        scenarioRegistry = ScenarioRegistry(scenarioStore)
        systemApiPreferences = SystemApiPreferences(this)
        mcpServerStore = McpServerStore(this, storageDispatchers)
        appUiMapStore = AppUiMapStore(this, storageDispatchers)
        appExplorerSession = AppExplorerSession(
            destinations = deviceDestinations,
            appContext = this,
            store = appUiMapStore,
            scope = applicationScope,
        )
        appExplorerBatchSession = AppExplorerBatchSession.create(
            destinations = deviceDestinations,
            appContext = this,
            store = appUiMapStore,
            defaultAppsStore = defaultAppsStore,
            scope = applicationScope,
        )
        selfCheckSession = SelfCheckSession(
            scope = applicationScope,
            runnerFactory = {
                SelfCheckRunner(AndroidSelfCheckDeps(this@VoxApp, deviceDestinations))
            },
        )
        modelDownloadManager = ModelDownloadManager(
            storage = modelStorage,
            preferences = modelPreferences,
            networkGuard = networkGuard,
        )
        modelDownloadManager.refreshStates()
        onDeviceModelStore = OnDeviceModelStore(this)
        onDeviceModelStore.refreshStates()
        autoFactExtractor = AutoFactExtractor(
            memory = chatMemoryStore,
            llmProvider = {
                LlmFactory.create(
                    this,
                    settingsStore.loadConfig(),
                    modelStore = onDeviceModelStore,
                )
            },
            scope = applicationScope,
        )
        owner.attach(::createAssistant)
        scenarioBatchSession = ScenarioBatchFactory.create(this)
        installStopHooks()
        agentSession.ensureTts()
        startLocalStoreLoads()
    }

    override fun bindAssistant(): () -> Unit {
        val bound = owner.attach(::createAssistant)
        return {
            if (owner.session === bound) {
                owner.close(bound)
                // Chat remains available even with accessibility disabled.
                owner.attach(::createAssistant)
                installStopHooks()
            }
        }
    }

    private fun createAssistant(session: AssistRuntime) {
        val host = DefaultAssistRuntimeHost(this, session)
        session.host = host
        session.actionRecipeRecorder = actionRecipeRecorder
        val recipeMatcher = ActionRecipeMatcher(actionMemoryStore)
        // Device gateway resolves transparency lazily so init order stays safe.
        val recipeReplayer = ActionRecipeReplayer(
            device = AndroidActionRecipeDeviceGateway(
                context = this,
                progress = RecipeProgressPort {
                    val tracker = session.actionTransparency?.tracker
                        ?: return@RecipeProgressPort null
                    object : RecipeProgress {
                        override fun isRunning() = tracker.isRunning()

                        override fun report(type: String, description: String) {
                            val step = tracker.beginStep(
                                type = type,
                                humanDescription = description,
                            )
                            tracker.completeStep(step)
                        }
                    }
                },
            ),
            store = actionMemoryStore,
        )
        val agentSession = AgentSessionController(
            runtime = session,
            appScope = applicationScope,
            appContext = this,
            host = host,
            autoFactExtractor = autoFactExtractor,
            actionRecipeRecorder = actionRecipeRecorder,
            actionRecipeMatcher = recipeMatcher,
            actionRecipeReplayer = recipeReplayer,
            defaultAppsProvider = {
                defaultAppsStore.resolvedMap(
                    installedPackages = InstalledAppsCatalog.fromContext(
                        this,
                    ).installedPackageNames(),
                    clearStale = false,
                )
            },
        )
        val actionTransparency = ActionTransparencyCoordinator(
            runtime = session,
            planRepository = planRepository,
            speakStep = { phrase -> agentSession.speakStepPhrase(phrase) },
            cancelAgent = { agentSession.cancelActive() },
            localeProvider = { ru.vox.assistant.i18n.VoxLocale.agentLocale(this) },
            appScope = applicationScope,
        )
        actionTransparency.installHooks()
        agentSession.actionTransparency = actionTransparency
        session.agentSession = agentSession
        session.actionTransparency = actionTransparency
    }

    private fun installStopHooks() {
        // Overlay Stop: full cancel for agent + explorer + scenarios + self-check.
        OverlayStopDispatcher.install(
            stopAgent = { agentSession.stopByUserOverlayButton() },
            explorer = appExplorerSession,
            batch = appExplorerBatchSession,
            stopSelfCheck = { selfCheckSession.stop() },
            scenarios = scenarioBatchSession,
        )
        OverlayStopDispatcher.installBatchLifecycle(
            batch = appExplorerBatchSession,
            scenarios = scenarioBatchSession,
            explorer = appExplorerSession,
        )
    }

    private fun startLocalStoreLoads() {
        applicationScope.launch {
            chatMemoryStore.load()
            actionMemoryStore.load()
            planRepository.load()
            voxTasksStore.load()
            voxNotesStore.load()
            scenarioStore.load()
            scenarioRegistry.refresh()
            mcpServerStore.load()
            appUiMapStore.load()
        }
    }

    /**
     * Debug-only disk I/O detection. Log penalty (not death) so OEM/startup noise
     * stays diagnosable without crashing interaction while storage migrates off main.
     */
    private fun enableDebugStrictMode() {
        if (!BuildConfig.DEBUG) return
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .penaltyLog()
                .build(),
        )
    }

    fun hasLanguagePreferences(): Boolean = ::languagePreferences.isInitialized

    fun hasAgentSession(): Boolean = ::owner.isInitialized && owner.attached

    companion object {
        @Volatile
        lateinit var instance: VoxApp
            private set
    }
}
