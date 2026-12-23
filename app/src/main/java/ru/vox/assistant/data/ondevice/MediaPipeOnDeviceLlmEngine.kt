package ru.vox.assistant.data.ondevice

import android.content.Context
import com.google.common.util.concurrent.ListenableFuture
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import java.io.File
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.vox.core.debug.VoxDebugLog
import ru.vox.core.llm.OnDeviceGenerateOptions
import ru.vox.core.llm.OnDeviceGenerateResult
import ru.vox.core.llm.OnDeviceLlmEngine

/**
 * MediaPipe Tasks GenAI adapter. Isolates native SDK types behind [OnDeviceLlmEngine].
 */
class MediaPipeOnDeviceLlmEngine(
    context: Context,
) : OnDeviceLlmEngine {

    private val appContext = context.applicationContext
    private val mutex = Mutex()
    private val activeFuture = AtomicReference<ListenableFuture<String>?>(null)

    @Volatile
    private var inference: LlmInference? = null

    @Volatile
    override var loadedModelPath: String? = null
        private set

    @Volatile
    override var lastError: String? = null
        private set

    @Volatile
    override var lastLatencyMs: Long? = null
        private set

    override val engineId: String = ENGINE_ID

    override val isLoaded: Boolean
        get() = inference != null && loadedModelPath != null

    override suspend fun ensureLoaded(
        modelPath: String,
        options: OnDeviceGenerateOptions,
    ): Boolean = mutex.withLock {
        withContext(Dispatchers.IO) {
            val file = File(modelPath)
            if (!file.isFile || file.length() <= 0L) {
                lastError = "Model file missing: $modelPath"
                return@withContext false
            }
            if (inference != null && loadedModelPath == modelPath) {
                return@withContext true
            }
            unloadLocked()
            val contextLimit = OnDeviceModelCatalog.resolveMaxContextTokens(path = modelPath)
            val sanitized = OnDeviceGenerateOptions.sanitized(
                maxTokens = options.maxTokens,
                temperature = options.temperature,
                topK = options.topK,
                contextLimit = contextLimit,
            )
            val backends = listOf(LlmInference.Backend.GPU, LlmInference.Backend.CPU)
            var lastThrowable: Throwable? = null
            for (backend in backends) {
                try {
                    val inferenceOptions = LlmInference.LlmInferenceOptions.builder()
                        .setModelPath(modelPath)
                        .setMaxTokens(sanitized.maxTokens)
                        .setPreferredBackend(backend)
                        .build()
                    inference = LlmInference.createFromOptions(appContext, inferenceOptions)
                    loadedModelPath = modelPath
                    lastError = null
                    VoxDebugLog.i(TAG, "loaded model backend=$backend path=$modelPath")
                    return@withContext true
                } catch (oom: OutOfMemoryError) {
                    lastThrowable = oom
                    lastError = "Out of memory while loading model"
                    unloadLocked()
                    return@withContext false
                } catch (t: Throwable) {
                    lastThrowable = t
                    VoxDebugLog.w(TAG, "load failed backend=$backend: ${t.message}")
                    unloadLocked()
                }
            }
            lastError = lastThrowable?.message ?: "Failed to initialize MediaPipe LLM"
            false
        }
    }

    override suspend fun generate(
        prompt: String,
        options: OnDeviceGenerateOptions,
    ): OnDeviceGenerateResult = mutex.withLock {
        withContext(Dispatchers.Default) {
            val engine = inference
            if (engine == null) {
                return@withContext OnDeviceGenerateResult.Failure(
                    message = lastError ?: "On-device engine is not loaded",
                )
            }
            val contextLimit = OnDeviceModelCatalog.resolveMaxContextTokens(
                path = loadedModelPath,
            )
            val sanitized = OnDeviceGenerateOptions.sanitized(
                maxTokens = options.maxTokens,
                temperature = options.temperature,
                topK = options.topK,
                contextLimit = contextLimit,
            )
            val startedAt = System.nanoTime()
            var session: LlmInferenceSession? = null
            try {
                val sessionOptions = LlmInferenceSession.LlmInferenceSessionOptions.builder()
                    .setTemperature(sanitized.temperature)
                    .setTopK(sanitized.topK)
                    .build()
                session = LlmInferenceSession.createFromOptions(engine, sessionOptions)
                session.addQueryChunk(prompt)
                val future = session.generateResponseAsync()
                activeFuture.set(future)
                val text = future.get()
                val latency = (System.nanoTime() - startedAt) / 1_000_000L
                lastLatencyMs = latency
                lastError = null
                OnDeviceGenerateResult.Success(text = text.orEmpty(), latencyMs = latency)
            } catch (oom: OutOfMemoryError) {
                lastError = "Out of memory during generation"
                OnDeviceGenerateResult.Failure(
                    message = lastError!!,
                    isOutOfMemory = true,
                    cause = oom,
                )
            } catch (ce: CancellationException) {
                lastError = "Generation cancelled"
                OnDeviceGenerateResult.Failure(message = lastError!!, cause = ce)
            } catch (ee: ExecutionException) {
                val cause = ee.cause ?: ee
                if (cause is CancellationException || cause is java.util.concurrent.CancellationException) {
                    lastError = "Generation cancelled"
                } else {
                    lastError = cause.message ?: "On-device generation failed"
                }
                OnDeviceGenerateResult.Failure(message = lastError!!, cause = cause)
            } catch (t: Throwable) {
                lastError = t.message ?: "On-device generation failed"
                OnDeviceGenerateResult.Failure(message = lastError!!, cause = t)
            } finally {
                activeFuture.set(null)
                runCatching { session?.close() }
            }
        }
    }

    override fun cancel() {
        activeFuture.getAndSet(null)?.cancel(true)
    }

    override suspend fun unload() = mutex.withLock {
        withContext(Dispatchers.IO) { unloadLocked() }
    }

    private fun unloadLocked() {
        cancel()
        runCatching { inference?.close() }
        inference = null
        loadedModelPath = null
    }

    companion object {
        const val ENGINE_ID = "mediapipe-tasks-genai"
        private const val TAG = "MediaPipeOnDevice"
    }
}
