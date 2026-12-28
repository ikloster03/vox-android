package ru.vox.assistant.data.selfcheck

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.speech.tts.TextToSpeech
import androidx.core.content.ContextCompat
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import java.io.File
import ru.vox.assistant.VoxApp
import ru.vox.assistant.appfunctions.AppFunctionManagerBridge
import ru.vox.assistant.appfunctions.AppFunctionsCatalog
import ru.vox.assistant.appfunctions.AppFunctionsStatus
import ru.vox.assistant.data.LlmFactory
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.assistant.data.defaultapps.DefaultAppCategory
import ru.vox.assistant.data.defaultapps.VoxBuiltInApps
import ru.vox.assistant.data.models.ModelCatalog
import ru.vox.assistant.data.models.ModelSource
import ru.vox.assistant.data.models.SttEngineResolver
import ru.vox.assistant.data.ondevice.MediaPipeOnDeviceLlmEngine
import ru.vox.assistant.data.systemapi.SystemApiKind
import ru.vox.assistant.data.systemapi.SystemApiToolGate
import ru.vox.assistant.device.AppLauncher
import ru.vox.assistant.device.InstalledAppsCatalog
import ru.vox.assistant.device.ScreenSnapshotWaiter
import ru.vox.assistant.ui.navigation.VoxNavigation
import ru.vox.core.agent.CurrentTimeFormatter
import ru.vox.core.audio.AndroidSpeechRecognizerSttEngine
import ru.vox.core.audio.RecognitionServiceSelector
import ru.vox.core.audio.SherpaOnnxSttEngine
import ru.vox.core.data.notes.NoteListFilter
import ru.vox.core.data.notes.NotePatch
import ru.vox.core.data.notes.OptionalNoteString
import ru.vox.core.data.tasks.TaskListFilter
import ru.vox.core.debug.SelfCheckStatus
import ru.vox.core.debug.VoxDebugLog
import ru.vox.core.llm.OnDeviceGenerateOptions
import ru.vox.core.llm.OnDeviceGenerateResult
import ru.vox.feature.a11y.OverlayHighlightState
import ru.vox.feature.a11y.VoxAccessibilityService

/**
 * Production [SelfCheckDeps] wired to live Vox stores and services.
 * Never logs or returns PII — only counts and diagnostic codes.
 */
class AndroidSelfCheckDeps(
    private val appContext: Context,
) : SelfCheckDeps {

    private val app: VoxApp get() = appContext.applicationContext as VoxApp

    override fun probeDefaultApps(): DefaultAppsProbeResult {
        val store = app.defaultAppsStore
        val installed = runCatching {
            InstalledAppsCatalog.fromContext(appContext).installedPackageNames()
        }.getOrDefault(emptySet())
        val categoryIds = DefaultAppCategory.entries.map { it.id }
        val resolvedInstalled = linkedSetOf<String>()
        val storedUninstalled = linkedSetOf<String>()
        for (category in DefaultAppCategory.entries) {
            val stored = store.stored(category)
            val effective = store.get(category)
            when {
                effective != null &&
                    (
                        VoxBuiltInApps.isVoxPackage(effective.packageName) ||
                            installed.any { it.equals(effective.packageName, ignoreCase = true) }
                        ) -> {
                    resolvedInstalled.add(category.id)
                }
                stored != null &&
                    !VoxBuiltInApps.isVoxPackage(stored.packageName) &&
                    installed.none { it.equals(stored.packageName, ignoreCase = true) } -> {
                    storedUninstalled.add(category.id)
                }
            }
        }
        val evaluation = SelfCheckDefaultAppsPolicy.evaluate(
            categoryIds = categoryIds,
            resolvedInstalled = resolvedInstalled,
            storedUninstalled = storedUninstalled,
        )
        return DefaultAppsProbeResult(
            total = evaluation.total,
            assigned = evaluation.assigned,
            missing = evaluation.missing,
            uninstalled = evaluation.uninstalled,
            note = evaluation.note,
        )
    }

    override fun permissions(): PermissionSnapshot {
        val mic = granted(Manifest.permission.RECORD_AUDIO)
        val notifications = if (Build.VERSION.SDK_INT >= 33) {
            granted(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
        val contacts = SystemApiToolGate.isGranted(appContext, SystemApiKind.CONTACTS)
        val calls = SystemApiToolGate.isGranted(appContext, SystemApiKind.CALLS)
        val sms = SystemApiToolGate.isGranted(appContext, SystemApiKind.SMS)
        val calendar = SystemApiToolGate.isGranted(appContext, SystemApiKind.CALENDAR)
        val a11ySettings = isAccessibilityListedInSettings(appContext)
        val a11yActive = VoxAccessibilityService.instance != null
        val assistant = readAssistantComponent(appContext)
        val assistantOk = assistant.contains("vox", ignoreCase = true)
        val systemBits = SystemApiKind.entries
            .filter { it != SystemApiKind.APP_FUNCTIONS }
            .joinToString(separator = " ") { kind ->
                val ok = SystemApiToolGate.isGranted(appContext, kind) ||
                    !kind.needsRuntimePermission
                "sys_${kind.id}=${if (ok) "ok" else "no"}"
            }
        val afUnavailable = AppFunctionsStatus.isUnavailable(
            sdkInt = Build.VERSION.SDK_INT,
            managerAvailable = AppFunctionManagerBridge.isManagerAvailable(appContext),
        )
        val afGranted = AppFunctionsCatalog.hasPermission(appContext)
        val afNote = when {
            afUnavailable -> "appFunctions=unavailable"
            afGranted -> "appFunctions=ok"
            else -> "appFunctions=no_permission"
        }
        return PermissionSnapshot(
            mic = mic,
            notifications = notifications,
            contacts = contacts,
            calls = calls,
            sms = sms,
            calendar = calendar,
            a11ySettingsEnabled = a11ySettings || a11yActive,
            a11yServiceActive = a11yActive,
            digitalAssistantConfigured = assistantOk,
            digitalAssistantComponent = if (assistantOk) "vox" else "other_or_none",
            systemApisNote = systemBits,
            appFunctionsNote = afNote,
        )
    }

    override fun probeOverlay(): OverlayProbeResult {
        val service = VoxAccessibilityService.instance
        if (service == null) {
            return OverlayProbeResult(attempted = false, ok = false, note = "service=NOT_ACTIVE")
        }
        return try {
            service.updateHighlight(
                OverlayHighlightState(visible = true, paused = false, label = "Self-Check"),
            )
            service.updateHighlight(
                OverlayHighlightState(visible = true, paused = false, label = "Self-Check OK"),
            )
            OverlayProbeResult(attempted = true, ok = true, note = "show_update_hide=ok")
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "overlay probe failed: ${t.javaClass.simpleName}")
            OverlayProbeResult(
                attempted = true,
                ok = false,
                note = "exception=${t.javaClass.simpleName}",
            )
        } finally {
            runCatching { service.hideHighlightImmediate() }
        }
    }

    override fun hideOverlay() {
        VoxAccessibilityService.instance?.hideHighlightImmediate()
    }

    override fun probeTasks(): CrudProbeResult {
        val store = app.voxTasksStore
        val title = SelfCheckRunner.syntheticTitle(UUID.randomUUID().toString().take(8))
        var id: Long? = null
        return try {
            val created = store.createTask(title = title, description = "self-check")
            id = created.id
            val read = store.getTask(created.id)
            if (read == null || !read.title.startsWith(SelfCheckRunner.SYNTHETIC_PREFIX)) {
                return CrudProbeResult(false, "read_back=fail")
            }
            val toggled = store.setCompleted(created.id, true)
            if (toggled == null || !toggled.isCompleted) {
                return CrudProbeResult(false, "toggle=fail")
            }
            CrudProbeResult(true, "crud=ok")
        } catch (t: Throwable) {
            CrudProbeResult(false, "exception=${t.javaClass.simpleName}")
        } finally {
            id?.let { runCatching { store.deleteTask(it) } }
            // Belt-and-suspenders: purge any leftover synthetic titles.
            store.listTasks(TaskListFilter(includeCompleted = true))
                .filter { it.title.startsWith(SelfCheckRunner.SYNTHETIC_PREFIX) }
                .forEach { leftover -> runCatching { store.deleteTask(leftover.id) } }
        }
    }

    override fun probeNotes(): CrudProbeResult {
        val store = app.voxNotesStore
        val title = SelfCheckRunner.syntheticTitle(UUID.randomUUID().toString().take(8))
        var id: Long? = null
        return try {
            val created = store.createNote(title = title, content = "self-check")
            id = created.id
            val read = store.getNote(created.id)
            if (read == null || !read.title.startsWith(SelfCheckRunner.SYNTHETIC_PREFIX)) {
                return CrudProbeResult(false, "read_back=fail")
            }
            store.updateNote(
                created.id,
                NotePatch(content = OptionalNoteString("self-check-updated")),
            )
            CrudProbeResult(true, "crud=ok")
        } catch (t: Throwable) {
            CrudProbeResult(false, "exception=${t.javaClass.simpleName}")
        } finally {
            id?.let { runCatching { store.deleteNote(it) } }
            store.listNotes(NoteListFilter())
                .filter { it.title.startsWith(SelfCheckRunner.SYNTHETIC_PREFIX) }
                .forEach { leftover -> runCatching { store.deleteNote(leftover.id) } }
        }
    }

    override fun probePlan(): PlanProbeResult {
        val orphans = app.planRepository.list()
            .count { it.status == PlanTaskStatus.IN_PROGRESS }
        val timeText = runCatching { CurrentTimeFormatter.formatForTool() }.getOrDefault("")
        val timeOk = timeText.isNotBlank() && timeText.length >= 8
        val note = "orphans_in_progress=$orphans timeLen=${timeText.length} timeOk=$timeOk"
        return PlanProbeResult(
            orphanInProgressCount = orphans,
            timeOk = timeOk,
            timeSampleLen = timeText.length,
            note = note,
        )
    }

    override fun probeMemory(): MemoryProbeResult {
        val facts = app.chatMemoryStore.facts.value.size
        val recipes = app.actionMemoryStore.list().size
        return MemoryProbeResult(factCount = facts, recipeCount = recipes)
    }

    override suspend fun probeVoice(): VoiceProbeResult {
        val locale = Locale.getDefault()
        val localeTag = if (locale.language.startsWith("ru", ignoreCase = true)) {
            "ru_RU"
        } else {
            "en_US"
        }
        val sessionReady = runCatching { app.agentSession.isTtsReady() }.getOrDefault(false)
        val decision = SelfCheckTtsPolicy.decide(sessionReady)
        val ttsDecision = if (decision.path == SelfCheckTtsPolicy.ProbePath.SESSION) {
            decision
        } else {
            probeTtsCold(localeTag)
        }
        val own = appContext.packageName
        val candidates = runCatching {
            AndroidSpeechRecognizerSttEngine.queryRecognitionServices(appContext)
        }.getOrDefault(emptyList())
        val preferred = app.modelPreferences.preferredRecognitionService
        val selected = RecognitionServiceSelector.select(
            ownPackage = own,
            candidates = candidates,
            preferredComponentFlattened = preferred,
        )
        val sttPkg = selected?.packageName
        val isSelf = sttPkg != null && sttPkg.equals(own, ignoreCase = true)
        return VoiceProbeResult(
            ttsOk = ttsDecision.ttsOk,
            ttsLocale = localeTag,
            ttsNote = ttsDecision.ttsNote,
            sttResolvedPackage = sttPkg,
            sttIsSelfPackage = isSelf,
            sttNote = "candidates=${candidates.size} resolved=${sttPkg ?: "none"}",
        )
    }

    override fun probeLlm(): LlmProbeResult {
        val config = app.settingsStore.loadConfig()
        val engine = LlmFactory.sharedEngineOrNull()
        val onDevice = app.onDeviceModelStore
        // Never touch apiKey value beyond blank check.
        val configured = config.apiKey.isNotBlank()
        val connectivity = if (configured) {
            // Lightweight non-hanging signal: report configured only (no network call
            // that could block Self-Check). Optional ping is intentionally omitted
            // to keep the suite deterministic and offline-safe.
            "skipped_offline_safe"
        } else {
            null
        }
        // Match Diagnostics: live engine id, else configured MediaPipe constant.
        return LlmProbeResult(
            provider = config.kind.name.lowercase(Locale.US),
            model = config.model.ifBlank { "none" },
            apiKeyConfigured = configured,
            onDeviceMode = config.executionMode.name,
            onDeviceEngine = SelfCheckLlmPolicy.resolveEngineId(engine?.engineId),
            onDeviceActiveModel = SelfCheckLlmPolicy.resolveActiveModelId(onDevice.activeModelId),
            downloadedCount = onDevice.downloadedCount(),
            lastError = engine?.lastError?.take(80),
            connectivity = connectivity,
        )
    }

    override suspend fun probeOnDeviceLlmSmoke(): OnDeviceLlmSmokeProbeResult {
        val onDevice = app.onDeviceModelStore
        val downloaded = onDevice.listDownloadedModels()
        if (downloaded.isEmpty()) {
            val outcome = SelfCheckOnDeviceLlmPolicy.notDownloaded()
            return OnDeviceLlmSmokeProbeResult(
                downloadedCount = 0,
                skipped = true,
                note = outcome.note,
            )
        }
        val activeId = onDevice.activeModelId
        val model = downloaded.firstOrNull { it.id == activeId } ?: downloaded.first()
        val engineId = SelfCheckLlmPolicy.resolveEngineId(LlmFactory.sharedEngineOrNull()?.engineId)
        val file = File(model.absolutePath)
        if (!file.isFile || file.length() <= 0L) {
            val outcome = SelfCheckOnDeviceLlmPolicy.fileMissing(model.id, engineId)
            return OnDeviceLlmSmokeProbeResult(
                downloadedCount = downloaded.size,
                ok = false,
                modelSlug = model.id,
                engineId = engineId,
                errorClass = "file_missing",
                note = outcome.note,
            )
        }
        val localeTag = Locale.getDefault().toLanguageTag()
        val prompt = SelfCheckOnDeviceLlmPolicy.smokePrompt(localeTag)
        val shared = LlmFactory.sharedEngineOrNull()
        val engine = shared ?: MediaPipeOnDeviceLlmEngine(appContext)
        val ownedEngine = shared == null
        return try {
            withContext(Dispatchers.Default) {
                val timed = withTimeoutOrNull(SelfCheckOnDeviceLlmPolicy.SMOKE_TIMEOUT_MS) {
                    val options = OnDeviceGenerateOptions.sanitized(
                        maxTokens = SelfCheckOnDeviceLlmPolicy.SMOKE_MAX_TOKENS,
                        temperature = 0.1f,
                        contextLimit = onDevice.activeModelContextLimit(),
                    )
                    val loaded = runCatching {
                        engine.ensureLoaded(model.absolutePath, options)
                    }.getOrElse { t ->
                        VoxDebugLog.e(TAG, "on-device LLM load failed: ${t.javaClass.simpleName}")
                        return@withTimeoutOrNull OnDeviceLlmSmokeProbeResult(
                            downloadedCount = downloaded.size,
                            ok = false,
                            modelSlug = model.id,
                            engineId = engineId,
                            errorClass = t.javaClass.simpleName,
                            note = SelfCheckOnDeviceLlmPolicy.failure(
                                model.id,
                                engineId,
                                t.javaClass.simpleName,
                            ).note,
                        )
                    }
                    if (!loaded) {
                        val err = engine.lastError?.take(40) ?: "load_failed"
                        return@withTimeoutOrNull OnDeviceLlmSmokeProbeResult(
                            downloadedCount = downloaded.size,
                            ok = false,
                            modelSlug = model.id,
                            engineId = engineId,
                            errorClass = "load_failed",
                            note = SelfCheckOnDeviceLlmPolicy.failure(
                                model.id,
                                engineId,
                                err,
                            ).note,
                        )
                    }
                    val result = runCatching {
                        engine.generate(prompt, options)
                    }.getOrElse { t ->
                        VoxDebugLog.e(TAG, "on-device LLM generate failed: ${t.javaClass.simpleName}")
                        return@withTimeoutOrNull OnDeviceLlmSmokeProbeResult(
                            downloadedCount = downloaded.size,
                            ok = false,
                            modelSlug = model.id,
                            engineId = engineId,
                            errorClass = t.javaClass.simpleName,
                            note = SelfCheckOnDeviceLlmPolicy.failure(
                                model.id,
                                engineId,
                                t.javaClass.simpleName,
                            ).note,
                        )
                    }
                    when (result) {
                        is OnDeviceGenerateResult.Success -> {
                            val outcome = SelfCheckOnDeviceLlmPolicy.success(
                                modelSlug = model.id,
                                engineId = engineId,
                                latencyMs = result.latencyMs,
                                responseLen = result.text.length,
                            )
                            OnDeviceLlmSmokeProbeResult(
                                downloadedCount = downloaded.size,
                                ok = outcome.status == SelfCheckStatus.PASS,
                                modelSlug = model.id,
                                engineId = engineId,
                                latencyMs = result.latencyMs,
                                responseLen = result.text.length,
                                note = outcome.note,
                            )
                        }
                        is OnDeviceGenerateResult.Failure -> {
                            val err = result.message.take(40).ifBlank {
                                result.cause?.javaClass?.simpleName ?: "generate_failed"
                            }
                            OnDeviceLlmSmokeProbeResult(
                                downloadedCount = downloaded.size,
                                ok = false,
                                modelSlug = model.id,
                                engineId = engineId,
                                errorClass = err,
                                note = SelfCheckOnDeviceLlmPolicy.failure(
                                    model.id,
                                    engineId,
                                    err,
                                ).note,
                            )
                        }
                    }
                }
                timed ?: OnDeviceLlmSmokeProbeResult(
                    downloadedCount = downloaded.size,
                    ok = false,
                    modelSlug = model.id,
                    engineId = engineId,
                    timedOut = true,
                    errorClass = "timeout",
                    note = SelfCheckOnDeviceLlmPolicy.failure(
                        model.id,
                        engineId,
                        "timeout",
                        timedOut = true,
                    ).note,
                )
            }
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "on-device LLM smoke failed: ${t.javaClass.simpleName}")
            OnDeviceLlmSmokeProbeResult(
                downloadedCount = downloaded.size,
                ok = false,
                modelSlug = model.id,
                engineId = engineId,
                errorClass = t.javaClass.simpleName,
                note = SelfCheckOnDeviceLlmPolicy.failure(
                    model.id,
                    engineId,
                    t.javaClass.simpleName,
                ).note,
            )
        } finally {
            runCatching { engine.cancel() }
            if (ownedEngine) {
                runCatching { engine.unload() }
            }
        }
    }

    override suspend fun probeLocalStt(): LocalSttProbeResult {
        val activeStt = runCatching {
            SttEngineResolver.resolveActiveSttModelId(app.modelPreferences)
        }.getOrDefault(ModelCatalog.SYSTEM_STT_ID)
        val downloadable = ModelCatalog.sttModels().mapNotNull { model ->
            val source = model.source as? ModelSource.Downloadable ?: return@mapNotNull null
            model to source
        }
        val downloaded = downloadable.filter { (model, source) ->
            runCatching {
                app.modelStorage.isDownloaded(model.id, source.fileName)
            }.getOrDefault(false)
        }
        if (downloaded.isEmpty()) {
            val outcome = SelfCheckLocalSttPolicy.notDownloaded(activeStt)
            return LocalSttProbeResult(
                downloadedCount = 0,
                skipped = true,
                activeStt = activeStt,
                note = outcome.note,
            )
        }
        val (model, source) = downloaded.first()
        val engineId = "sherpa-onnx"
        val t0 = System.currentTimeMillis()
        var sherpa: SherpaOnnxSttEngine? = null
        return try {
            val fileOk = runCatching {
                app.modelStorage.isDownloaded(model.id, source.fileName)
            }.getOrDefault(false)
            if (!fileOk) {
                val outcome = SelfCheckLocalSttPolicy.fileInvalid(model.id, engineId)
                return LocalSttProbeResult(
                    downloadedCount = downloaded.size,
                    ok = false,
                    modelSlug = model.id,
                    engineId = engineId,
                    activeStt = activeStt,
                    errorClass = "file_invalid",
                    released = true,
                    note = outcome.note,
                )
            }
            if (!SttEngineResolver.isOnDeviceSttRuntimeReady()) {
                val initMs = System.currentTimeMillis() - t0
                val outcome = SelfCheckLocalSttPolicy.runtimeNotReady(model.id, engineId, initMs)
                return LocalSttProbeResult(
                    downloadedCount = downloaded.size,
                    ok = false,
                    warnRuntimeNotReady = true,
                    modelSlug = model.id,
                    engineId = engineId,
                    initMs = initMs,
                    activeStt = activeStt,
                    released = true,
                    note = outcome.note,
                )
            }
            // Runtime ready path: init without startListening; always destroy in finally.
            sherpa = SherpaOnnxSttEngine(appContext)
            val loaded = runCatching { sherpa!!.loadModels() }.getOrDefault(false)
            val initMs = System.currentTimeMillis() - t0
            if (!loaded) {
                val outcome = SelfCheckLocalSttPolicy.initFailed(model.id, engineId, "load_failed")
                return LocalSttProbeResult(
                    downloadedCount = downloaded.size,
                    ok = false,
                    modelSlug = model.id,
                    engineId = engineId,
                    initMs = initMs,
                    activeStt = activeStt,
                    errorClass = "load_failed",
                    released = true,
                    note = outcome.note,
                )
            }
            val outcome = SelfCheckLocalSttPolicy.success(model.id, engineId, initMs)
            LocalSttProbeResult(
                downloadedCount = downloaded.size,
                ok = true,
                modelSlug = model.id,
                engineId = engineId,
                initMs = initMs,
                activeStt = activeStt,
                released = true,
                note = outcome.note,
            )
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "local STT probe failed: ${t.javaClass.simpleName}")
            LocalSttProbeResult(
                downloadedCount = downloaded.size,
                ok = false,
                modelSlug = model.id,
                engineId = engineId,
                activeStt = activeStt,
                errorClass = t.javaClass.simpleName,
                released = true,
                note = SelfCheckLocalSttPolicy.initFailed(
                    model.id,
                    engineId,
                    t.javaClass.simpleName,
                ).note,
            )
        } finally {
            // Never leave recognizer/audio focus held — destroy without startListening.
            runCatching { sherpa?.destroy() }
        }
    }

    override suspend fun probeSafeNavigation(): NavProbeResult {
        val service = VoxAccessibilityService.instance
            ?: return NavProbeResult(skipped = false, ok = false, note = "service=NOT_ACTIVE")
        val targetCandidates = listOf(
            "com.android.settings",
            "com.android.deskclock",
            "com.google.android.deskclock",
            "com.miui.clock",
        )
        var launchedPkg: String? = null
        val t0 = System.currentTimeMillis()
        try {
            // Prefer Settings via explicit intent — never personal apps.
            val settingsIntent = Intent(Settings.ACTION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val canSettings = settingsIntent.resolveActivity(appContext.packageManager) != null
            if (canSettings) {
                appContext.startActivity(settingsIntent)
                launchedPkg = "com.android.settings"
            } else {
                for (pkg in targetCandidates.drop(1)) {
                    val result = AppLauncher.open(appContext, pkg)
                    if (result.ok) {
                        launchedPkg = result.packageName ?: pkg
                        break
                    }
                }
            }
            if (launchedPkg == null) {
                return NavProbeResult(ok = false, note = "launch=fail")
            }
            val own = appContext.packageName
            val snapshot = ScreenSnapshotWaiter.awaitUntil(
                read = {
                    val nodes = service.currentDistilledNodes()
                    val pkg = service.lastSnapshotPackage().orEmpty()
                    val windows = service.interactiveWindowCount()
                    Triple(pkg, windows, nodes.size)
                },
                predicate = { (pkg, windows, nodes) ->
                    SelfCheckSafeNavPolicy.isSettledTarget(
                        packageName = pkg,
                        nodesCount = nodes,
                        windowsCount = windows,
                        launchedPkg = launchedPkg,
                        ownPackage = own,
                    )
                },
                timeoutMs = SelfCheckSafeNavPolicy.SETTLE_TIMEOUT_MS,
                pollMs = SelfCheckSafeNavPolicy.SETTLE_POLL_MS,
            )
            val settleMs = System.currentTimeMillis() - t0
            val (pkg, windows, nodes) = snapshot
            val outcome = SelfCheckSafeNavPolicy.evaluateSettle(
                packageName = pkg,
                nodesCount = nodes,
                windowsCount = windows,
                launchedPkg = launchedPkg,
                ownPackage = own,
            )
            // Structural metrics only — never raw UI text.
            val metrics = ScreenReadMetrics(
                targetPkg = outcome.targetPkg,
                windowsCount = windows,
                nodesCount = nodes,
                settleMs = settleMs,
                settled = outcome.settled,
            )
            val note = when {
                outcome.settled -> "metrics_ok"
                outcome.warnOnlySystemUi -> "target=ignored_systemui_or_own"
                else -> "settle=timeout"
            }
            // ok=true only for real target; systemui-only is not ok (runner → WARN).
            return NavProbeResult(ok = outcome.settled, metrics = metrics, note = note)
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "safe nav failed: ${t.javaClass.simpleName}")
            return NavProbeResult(ok = false, note = "exception=${t.javaClass.simpleName}")
        } finally {
            hideOverlay()
            returnToVoxCleanly(service)
        }
    }

    override fun returnToVox() {
        val intent = Intent(appContext, ru.vox.assistant.MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
            )
            putExtra(
                ru.vox.assistant.MainActivity.EXTRA_OPEN_ROUTE,
                VoxNavigation.SELF_CHECK,
            )
        }
        runCatching { appContext.startActivity(intent) }
    }

    /**
     * Bring Vox forward without a Back storm. Prefer activity reorder; at most
     * one Back while still away; never Back once foreground is already Vox.
     */
    private suspend fun returnToVoxCleanly(service: VoxAccessibilityService) {
        val own = appContext.packageName
        returnToVox()
        delay(200)
        val foreground = service.lastSnapshotPackage()
        if (SelfCheckSafeNavPolicy.shouldPressBack(foreground, backsAlreadyPressed = 0, ownPackage = own)) {
            runCatching { service.performGlobalBack() }
        }
    }

    /**
     * Cold TTS probe: construct on Main, await init off Main (so the Main looper
     * can deliver the TTS callback), then shutdown on Main in finally.
     */
    private suspend fun probeTtsCold(localeTag: String): SelfCheckTtsPolicy.Decision {
        val engineRef = AtomicReference<TextToSpeech?>(null)
        return try {
            val initOk = withTimeoutOrNull(SelfCheckTtsPolicy.COLD_INIT_TIMEOUT_MS) {
                suspendCancellableCoroutine { cont ->
                    val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
                    mainHandler.post {
                        try {
                            val engine = TextToSpeech(appContext.applicationContext) { code ->
                                if (cont.isActive) {
                                    cont.resume(code == TextToSpeech.SUCCESS)
                                }
                            }
                            engineRef.set(engine)
                        } catch (t: Throwable) {
                            VoxDebugLog.e(TAG, "tts cold construct failed: ${t.javaClass.simpleName}")
                            if (cont.isActive) cont.resume(false)
                        }
                    }
                }
            }
            if (initOk == true) {
                withContext(Dispatchers.Main.immediate) {
                    val locale = if (localeTag.startsWith("ru")) {
                        Locale.forLanguageTag("ru-RU")
                    } else {
                        Locale.forLanguageTag("en-US")
                    }
                    runCatching { engineRef.get()?.language = locale }
                }
                SelfCheckTtsPolicy.coldResult(initOk = true, timedOut = false)
            } else if (initOk == null) {
                SelfCheckTtsPolicy.coldResult(initOk = false, timedOut = true)
            } else {
                SelfCheckTtsPolicy.coldResult(initOk = false, timedOut = false)
            }
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "tts cold probe failed: ${t.javaClass.simpleName}")
            SelfCheckTtsPolicy.coldResult(initOk = false, timedOut = false)
        } finally {
            withContext(Dispatchers.Main.immediate) {
                runCatching { engineRef.getAndSet(null)?.shutdown() }
            }
        }
    }

    private fun granted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) ==
            PackageManager.PERMISSION_GRANTED

    companion object {
        private const val TAG = "SelfCheckDeps"

        fun isAccessibilityListedInSettings(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ).orEmpty()
            return enabled.contains(context.packageName, ignoreCase = true) &&
                enabled.contains("VoxAccessibilityService", ignoreCase = true)
        }

        fun readAssistantComponent(context: Context): String {
            val keys = listOf("voice_interaction_service", "assistant", "voice_assistant")
            for (key in keys) {
                val value = runCatching {
                    Settings.Secure.getString(context.contentResolver, key)
                }.getOrNull()
                if (!value.isNullOrBlank()) return value
            }
            return ""
        }
    }
}
