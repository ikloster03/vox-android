package ru.vox.assistant.data.explorer

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.util.Locale
import ru.vox.core.debug.VoxDebugLog

/** One reusable TTS engine for batch announcements; released when the batch ends. */
internal class ExplorerBatchSpeaker(
    context: Context,
    private val localeIsRu: () -> Boolean,
) {
    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var engine: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null
    private var releaseRunnable: Runnable? = null

    fun speak(text: String) {
        if (text.isBlank()) return
        main.post {
            cancelRelease()
            try {
                val current = engine
                if (current != null && ready) {
                    current.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), UTTERANCE)
                    return@post
                }
                pending = text
                if (current != null) return@post
                val holder = arrayOfNulls<TextToSpeech>(1)
                holder[0] = TextToSpeech(appContext) { code ->
                    main.post { onInit(holder[0], code) }
                }
                engine = holder[0]
            } catch (t: Throwable) {
                VoxDebugLog.e(TAG, "speak failed: ${t.stackTraceToString()}")
            }
        }
    }

    /** Stops speech now, or after [afterMs] so a final announcement can finish. */
    fun release(afterMs: Long = 0L) {
        main.post {
            cancelRelease()
            if (afterMs <= 0L) {
                shutdown()
            } else {
                val runnable = Runnable { shutdown() }
                releaseRunnable = runnable
                main.postDelayed(runnable, afterMs)
            }
        }
    }

    private fun onInit(created: TextToSpeech?, code: Int) {
        if (created == null || created !== engine) return
        if (code != TextToSpeech.SUCCESS) {
            VoxDebugLog.w(TAG, "tts init failed code=$code")
            shutdown()
            return
        }
        ready = true
        created.language = Locale.forLanguageTag(if (localeIsRu()) "ru-RU" else "en-US")
        pending?.let { created.speak(it, TextToSpeech.QUEUE_FLUSH, Bundle(), UTTERANCE) }
        pending = null
    }

    private fun cancelRelease() {
        releaseRunnable?.let { main.removeCallbacks(it) }
        releaseRunnable = null
    }

    private fun shutdown() {
        val current = engine
        engine = null
        ready = false
        pending = null
        releaseRunnable = null
        if (current == null) return
        try {
            current.stop()
            current.shutdown()
        } catch (t: Throwable) {
            VoxDebugLog.w(TAG, "tts shutdown failed: ${t.stackTraceToString()}")
        }
    }

    private companion object {
        const val TAG = "ExplorerBatchTts"
        const val UTTERANCE = "explorer_batch"
    }
}
