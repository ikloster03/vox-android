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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import ru.vox.assistant.VoxApp
import ru.vox.assistant.appfunctions.AppFunctionManagerBridge
import ru.vox.assistant.appfunctions.AppFunctionsCatalog
import ru.vox.assistant.appfunctions.AppFunctionsStatus
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.assistant.data.systemapi.SystemApiKind
import ru.vox.assistant.data.systemapi.SystemApiToolGate
import ru.vox.assistant.device.AppLauncher
import ru.vox.assistant.device.ScreenSnapshotWaiter
import ru.vox.assistant.ui.navigation.VoxNavigation
import ru.vox.core.agent.CurrentTimeFormatter
import ru.vox.core.audio.AndroidSpeechRecognizerSttEngine
import ru.vox.core.audio.RecognitionServiceSelector
import ru.vox.core.data.notes.NoteListFilter
import ru.vox.core.data.notes.NotePatch
import ru.vox.core.data.notes.OptionalNoteString
import ru.vox.core.data.tasks.TaskListFilter
import ru.vox.core.debug.VoxDebugLog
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

    override fun probeVoice(): VoiceProbeResult {
        val locale = Locale.getDefault()
        val localeTag = if (locale.language.startsWith("ru", ignoreCase = true)) {
            "ru_RU"
        } else {
            "en_US"
        }
        val ttsOk = probeTtsInit(localeTag)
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
            ttsOk = ttsOk,
            ttsLocale = localeTag,
            ttsNote = if (ttsOk) "init=ok" else "init=fail",
            sttResolvedPackage = sttPkg,
            sttIsSelfPackage = isSelf,
            sttNote = "candidates=${candidates.size} resolved=${sttPkg ?: "none"}",
        )
    }

    override fun probeLlm(): LlmProbeResult {
        val config = app.settingsStore.loadConfig()
        val engine = ru.vox.assistant.data.LlmFactory.sharedEngineOrNull()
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
        return LlmProbeResult(
            provider = config.kind.name.lowercase(Locale.US),
            model = config.model.ifBlank { "none" },
            apiKeyConfigured = configured,
            onDeviceMode = config.executionMode.name,
            onDeviceEngine = engine?.engineId ?: "none",
            downloadedCount = onDevice.downloadedCount(),
            lastError = engine?.lastError?.take(80),
            connectivity = connectivity,
        )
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
            val snapshot = ScreenSnapshotWaiter.awaitUntil(
                read = {
                    val nodes = service.currentDistilledNodes()
                    val pkg = service.lastSnapshotPackage().orEmpty()
                    val windows = service.interactiveWindowCount()
                    Triple(pkg, windows, nodes.size)
                },
                predicate = { (pkg, windows, nodes) ->
                    pkg.isNotBlank() &&
                        !pkg.equals(appContext.packageName, ignoreCase = true) &&
                        windows > 0 &&
                        nodes > 0
                },
                timeoutMs = 4_000L,
                pollMs = 300L,
            )
            val settleMs = System.currentTimeMillis() - t0
            val (pkg, windows, nodes) = snapshot
            val settled = pkg.isNotBlank() &&
                !pkg.equals(appContext.packageName, ignoreCase = true) &&
                windows > 0 &&
                nodes > 0
            // Structural metrics only — never raw UI text.
            val metrics = ScreenReadMetrics(
                targetPkg = pkg.ifBlank { launchedPkg },
                windowsCount = windows,
                nodesCount = nodes,
                settleMs = settleMs,
                settled = settled,
            )
            return NavProbeResult(ok = settled, metrics = metrics, note = "metrics_ok")
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "safe nav failed: ${t.javaClass.simpleName}")
            return NavProbeResult(ok = false, note = "exception=${t.javaClass.simpleName}")
        } finally {
            hideOverlay()
            // Unwind with a few Back presses then return to Vox.
            repeat(3) {
                runCatching { service.performGlobalBack() }
                delay(200)
            }
            returnToVox()
        }
    }

    override fun returnToVox() {
        val intent = Intent(appContext, ru.vox.assistant.MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP,
            )
            putExtra(
                ru.vox.assistant.MainActivity.EXTRA_OPEN_ROUTE,
                VoxNavigation.SELF_CHECK,
            )
        }
        runCatching { appContext.startActivity(intent) }
    }

    private fun probeTtsInit(localeTag: String): Boolean {
        val latch = CountDownLatch(1)
        var ok = false
        val engine = TextToSpeech(appContext.applicationContext) { code ->
            ok = code == TextToSpeech.SUCCESS
            latch.countDown()
        }
        val finished = latch.await(3, TimeUnit.SECONDS)
        if (finished && ok) {
            val locale = if (localeTag.startsWith("ru")) {
                Locale.forLanguageTag("ru-RU")
            } else {
                Locale.forLanguageTag("en-US")
            }
            runCatching { engine.language = locale }
        }
        runCatching { engine.shutdown() }
        return finished && ok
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
