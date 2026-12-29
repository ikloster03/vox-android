package ru.vox.core.audio.tinyasr

import kotlin.math.PI
import kotlin.math.sin

/** Exercises the native pipeline on synthetic audio. Never touches the microphone. */
object TinyAsrProbe {

    data class Result(val initMs: Long, val decodeMs: Long)

    private const val CHUNKS = 12 // ~1 s

    /**
     * Loads the model, pushes one second of a quiet tone and finishes the session.
     * A model loaded only for this probe is unloaded again.
     */
    fun run(holder: TinyAsrModelHolder, files: TinyAsrModelFiles, language: String = "ru"): Result {
        val wasLoaded = holder.isLoaded
        val backend = holder.backend
        try {
            holder.acquire(files).use { lease ->
                val startedAt = System.nanoTime()
                val session = backend.newSession(lease.handle, language, 0)
                try {
                    val chunk = toneChunk()
                    repeat(CHUNKS) {
                        TinyAsrEventParser.parse(backend.push(session, chunk, chunk.size))
                    }
                    TinyAsrEventParser.parse(backend.finish(session))
                } finally {
                    backend.freeSession(session)
                }
                return Result(lease.initMs, (System.nanoTime() - startedAt) / 1_000_000)
            }
        } finally {
            if (!wasLoaded) holder.evict()
        }
    }

    private fun toneChunk(): FloatArray = FloatArray(TINYASR_CHUNK_SAMPLES) { i ->
        // 400 Hz fits a whole number of periods in one chunk.
        (0.05 * sin(2 * PI * 400 * i / TINYASR_SAMPLE_RATE)).toFloat()
    }
}
