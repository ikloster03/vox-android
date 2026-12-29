package ru.vox.assistant.data.selfcheck

import ru.vox.assistant.data.models.ModelPrefs
import ru.vox.assistant.data.models.ModelStorage
import ru.vox.assistant.data.models.SttEngineResolver
import ru.vox.assistant.data.models.TinyAsrModelPack
import ru.vox.core.audio.tinyasr.TinyAsrException
import ru.vox.core.audio.tinyasr.TinyAsrModelHolder
import ru.vox.core.audio.tinyasr.TinyAsrProbe
import ru.vox.core.audio.tinyasr.TinyAsrSttEngine
import ru.vox.core.debug.VoxDebugLog

/** Local STT Self-Check: mic-free recognition probe of the downloaded TinyASR model. Blocking. */
object TinyAsrSelfCheckProbe {

    private const val TAG = "SelfCheck"
    private const val ENGINE = TinyAsrSttEngine.ENGINE_ID
    private const val MODEL = TinyAsrModelPack.MODEL_NAME

    fun run(
        preferences: ModelPrefs,
        storage: ModelStorage,
        holder: TinyAsrModelHolder = TinyAsrModelHolder.shared,
    ): LocalSttProbeResult {
        val activeStt = SttEngineResolver.resolveActiveSttModelId(preferences, storage, holder.backend)
        if (!TinyAsrModelPack.isDownloaded(storage)) {
            return LocalSttProbeResult(
                downloadedCount = 0,
                skipped = true,
                activeStt = activeStt,
                note = SelfCheckLocalSttPolicy.notDownloaded(activeStt).note,
            )
        }
        val startedAt = System.nanoTime()
        return try {
            val result = TinyAsrProbe.run(holder, TinyAsrModelPack.modelFiles(storage))
            LocalSttProbeResult(
                downloadedCount = 1,
                ok = true,
                modelSlug = MODEL,
                engineId = ENGINE,
                initMs = result.initMs,
                activeStt = activeStt,
                released = true,
                note = SelfCheckLocalSttPolicy.success(MODEL, ENGINE, result.initMs).note +
                    " decodeMs=${result.decodeMs}",
            )
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "local STT probe failed: ${t.stackTraceToString()}")
            val elapsedMs = (System.nanoTime() - startedAt) / 1_000_000
            val code = (t as? TinyAsrException)?.code ?: t.javaClass.simpleName
            LocalSttProbeResult(
                downloadedCount = 1,
                ok = false,
                modelSlug = MODEL,
                engineId = ENGINE,
                initMs = elapsedMs,
                activeStt = activeStt,
                errorClass = code,
                released = true,
                note = "engine=$ENGINE model=$MODEL initMs=$elapsedMs " +
                    "reason=init_failed error=${code.take(64)}",
            )
        }
    }
}
