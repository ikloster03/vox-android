package ru.vox.assistant.data.scenarios

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.Locale
import ru.vox.assistant.BuildConfig
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.actionmemory.ActionRecipeRecorder
import ru.vox.assistant.data.actionmemory.AppPackageVersions
import ru.vox.assistant.data.defaultapps.DefaultAppCategory
import ru.vox.assistant.data.defaultapps.DefaultAppSelection
import ru.vox.assistant.data.explorer.AppExplorerSession
import ru.vox.assistant.data.explorer.ExplorerBatchSpeaker
import ru.vox.assistant.data.mediacleanup.AndroidMediaCleanupDevice
import ru.vox.assistant.data.mediacleanup.MediaCleanupRunner
import ru.vox.assistant.data.mediacleanup.profile.MediaControlsStrategyFactory
import ru.vox.assistant.data.mediacleanup.profile.RecentsStrategyFactory
import ru.vox.assistant.data.scenarios.profile.DeviceProfileDetector
import ru.vox.assistant.device.InstalledAppsCatalog
import ru.vox.assistant.i18n.AppLocaleController
import ru.vox.assistant.i18n.EffectiveAppLanguage
import ru.vox.core.data.scenarios.ScenarioType
import ru.vox.core.data.scenarios.SqliteScenarioLeftoverStore
import ru.vox.feature.a11y.OverlayHighlightState
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode
import ru.vox.feature.a11y.VoxAccessibilityService
import ru.vox.feature.a11y.VoxActionMarker

object ScenarioBatchFactory {

    fun localeIsRu(app: VoxApp): Boolean = AppLocaleController.resolveEffective(
        app.languagePreferences.load(),
        AppLocaleController.deviceLocale(app),
    ) == EffectiveAppLanguage.RU

    fun selections(app: VoxApp): Map<DefaultAppCategory, DefaultAppSelection?> =
        DefaultAppCategory.entries.associateWith { app.defaultAppsStore.get(it) }

    fun buildQueue(
        app: VoxApp,
        categoryFilter: String? = null,
        scenarioIdFilter: String? = null,
    ): ScenarioQueueBuilder.Result {
        val launchable = InstalledAppsCatalog.fromContext(app).installedPackageNames()
        return ScenarioQueueBuilder.build(
            scenarios = app.scenarioRegistry.listAll(),
            selections = selections(app),
            isInstalled = { pkg ->
                pkg.lowercase(Locale.US) in launchable ||
                    AppPackageVersions.installedVersionCodeOrNull(app, pkg) != null
            },
            isLaunchable = { pkg -> pkg.lowercase(Locale.US) in launchable },
            categoryFilter = categoryFilter,
            scenarioIdFilter = scenarioIdFilter,
        )
    }

    fun create(app: VoxApp): ScenarioBatchSession {
        val locale = { localeIsRu(app) }
        val speaker = ExplorerBatchSpeaker(app, locale)
        val mainHandler = Handler(Looper.getMainLooper())
        val device = AndroidScenarioDevice(app)
        val mediaDevice = AndroidMediaCleanupDevice(app)
        val romProfile = DeviceProfileDetector.current(app)
        val mediaRunner = MediaCleanupRunner(
            mediaDevice,
            RecentsStrategyFactory.create(romProfile),
            MediaControlsStrategyFactory.create(romProfile),
        )
        val custom = ScenarioAgentExecutor(
            device = device,
            agent = object : ScenarioAgentExecutor.Agent {
                override fun state(): ScenarioAgentExecutor.AgentState {
                    val st = app.agentSession.state.value
                    return ScenarioAgentExecutor.AgentState(
                        busy = st.busy,
                        completedSeq = st.completedSeq,
                        awaitingConfirmation = st.awaitingConfirmation,
                        awaitingClarification = st.awaitingClarification,
                        confirmationSummary = st.confirmationSummary,
                        responseText = st.responseText,
                        failed = st.lastTurnFailed,
                        tools = st.lastTurnTools,
                    )
                }

                override fun submit(text: String) =
                    app.agentSession.submit(text, scenarioTurn = true)
                override fun end() = app.agentSession.endScenarioTurn()
            },
            hasSendDefault = {
                listOf(
                    DefaultAppCategory.MESSENGER,
                    DefaultAppCategory.SMS,
                    DefaultAppCategory.MAIL,
                )
                    .any { app.defaultAppsStore.get(it) != null }
            },
        )
        val builtin = BuiltinScenarioExecutor(
            device = device,
            tasks = ru.vox.core.data.tasks.SyncVoxTasksAccess(
                app.voxTasksStore,
                app.storageDispatchers,
            ),
            notes = ru.vox.core.data.notes.SyncVoxNotesAccess(
                app.voxNotesStore,
                app.storageDispatchers,
            ),
            recipes = RecipeSink(app, ActionRecipeRecorder(app.actionMemoryStore)),
            media = mediaDevice,
            profile = romProfile,
            leftovers = SqliteScenarioLeftoverStore(app, app.storageDispatchers),
            agentFallback = { item, ctx, prompt ->
                val def = item.scenario.definition.copy(prompt = prompt)
                custom.execute(item.copy(scenario = Scenario(def, enabled = true)), ctx)
            },
        )
        return ScenarioBatchSession(
            scope = app.applicationScope,
            buildQueue = { buildQueue(app) },
            executeScenario = { item, ctx ->
                when (item.scenario.type) {
                    ScenarioType.BUILTIN -> builtin.execute(item, ctx)
                    ScenarioType.CUSTOM -> custom.execute(item, ctx)
                }
            },
            writeSummaryFile = { ScenarioBatchReportExporter.write(app, it, locale()) },
            speak = speaker::speak,
            releaseSpeech = speaker::release,
            returnToList = {
                VoxActionMarker.markVoxAction(durationMs = 3_000L)
                AppExplorerSession.launchExplorerList(app, "")
            },
            goHome = { VoxAccessibilityService.instance?.performGlobalHome() },
            showOverlay = { label ->
                VoxAccessibilityService.instance?.updateHighlight(
                    OverlayHighlightState(visible = true, paused = false, label = label),
                )
            },
            hideOverlay = {
                VoxAccessibilityService.instance?.hideHighlightImmediate()
                mainHandler.post { VoxAccessibilityService.instance?.hideHighlightImmediate() }
            },
            isA11yAlive = { VoxAccessibilityService.instance != null },
            canStart = {
                VoxAccessibilityService.instance != null &&
                    !app.appExplorerBatchSession.isRunning() &&
                    !app.appExplorerSession.state.value.running &&
                    !app.selfCheckSession.state.value.running &&
                    !app.agentSession.state.value.busy
            },
            localeIsRu = locale,
            mediaCleanup = mediaRunner,
            deviceProfile = romProfile,
            voxVersion = BuildConfig.VERSION_NAME,
            voxVersionCode = BuildConfig.VERSION_CODE,
        )
    }

    private class RecipeSink(
        private val context: Context,
        private val recorder: ActionRecipeRecorder,
    ) : ScenarioRecipeSink {
        override fun begin(query: String, packageName: String, appLabel: String) {
            recorder.begin(query)
            recorder.onOpenApp(
                packageName,
                appLabel,
                AppPackageVersions.versionCode(context, packageName),
                true,
            )
        }

        override fun click(node: DistilledNode) = recorder.onUiAction("click", node, null, true)

        override fun finish(success: Boolean) {
            val clicks = recorder.current()?.steps?.count { it.actionType == "click" } ?: 0
            recorder.commitIfSuccessful(success && clicks > 0)
        }
    }
}
