package ru.vox.assistant.data.selfcheck

/**
 * Injectable ports for [SelfCheckRunner] so unit tests can mock every subsystem.
 * All note strings MUST already be PII-safe (counts/codes only).
 */
data class PermissionSnapshot(
    val mic: Boolean,
    val notifications: Boolean,
    val contacts: Boolean,
    val calls: Boolean,
    val sms: Boolean,
    val calendar: Boolean,
    val a11ySettingsEnabled: Boolean,
    val a11yServiceActive: Boolean,
    val digitalAssistantConfigured: Boolean,
    val digitalAssistantComponent: String,
    val systemApisNote: String,
    val appFunctionsNote: String,
)

data class OverlayProbeResult(
    val attempted: Boolean,
    val ok: Boolean,
    val note: String,
)

data class CrudProbeResult(
    val ok: Boolean,
    val note: String,
)

data class PlanProbeResult(
    val orphanInProgressCount: Int,
    val timeOk: Boolean,
    val timeSampleLen: Int,
    val note: String,
)

data class MemoryProbeResult(
    val factCount: Int,
    val recipeCount: Int,
)

data class VoiceProbeResult(
    val ttsOk: Boolean,
    val ttsLocale: String,
    val ttsNote: String,
    val sttResolvedPackage: String?,
    val sttIsSelfPackage: Boolean,
    val sttNote: String,
)

data class LlmProbeResult(
    val provider: String,
    val model: String,
    val apiKeyConfigured: Boolean,
    val onDeviceMode: String,
    val onDeviceEngine: String,
    val onDeviceActiveModel: String = "none",
    val downloadedCount: Int,
    val lastError: String?,
    val connectivity: String?,
)

data class DefaultAppsProbeResult(
    val total: Int,
    val assigned: Int,
    val missing: List<String>,
    val uninstalled: List<String>,
    val note: String,
)

data class OnDeviceLlmSmokeProbeResult(
    val downloadedCount: Int,
    val skipped: Boolean = false,
    val ok: Boolean = false,
    val modelSlug: String = "none",
    val engineId: String = "none",
    val latencyMs: Long? = null,
    val responseLen: Int = 0,
    val timedOut: Boolean = false,
    val errorClass: String? = null,
    val note: String,
)

data class LocalSttProbeResult(
    val downloadedCount: Int,
    val skipped: Boolean = false,
    val ok: Boolean = false,
    val warnRuntimeNotReady: Boolean = false,
    val modelSlug: String = "none",
    val engineId: String = "none",
    val initMs: Long? = null,
    val activeStt: String = "android-speech-recognizer",
    val errorClass: String? = null,
    val released: Boolean = true,
    val note: String,
)

data class ScreenReadMetrics(
    val targetPkg: String,
    val windowsCount: Int,
    val nodesCount: Int,
    val settleMs: Long,
    val settled: Boolean,
)

data class NavProbeResult(
    val skipped: Boolean = false,
    val ok: Boolean = false,
    val metrics: ScreenReadMetrics? = null,
    val note: String,
)

data class MediaSessionProbeResult(
    val listenerEnabled: Boolean,
    val note: String,
)

interface SelfCheckDeps {
    fun permissions(): PermissionSnapshot
    fun probeDefaultApps(): DefaultAppsProbeResult
    fun probeOverlay(): OverlayProbeResult
    fun hideOverlay()
    fun probeTasks(): CrudProbeResult
    fun probeNotes(): CrudProbeResult
    fun probePlan(): PlanProbeResult
    fun probeMemory(): MemoryProbeResult
    suspend fun probeVoice(): VoiceProbeResult
    fun probeLlm(): LlmProbeResult
    suspend fun probeOnDeviceLlmSmoke(): OnDeviceLlmSmokeProbeResult
    suspend fun probeLocalStt(): LocalSttProbeResult
    suspend fun probeSafeNavigation(): NavProbeResult
    fun probeMediaSessions(): MediaSessionProbeResult
    fun returnToVox()
}
