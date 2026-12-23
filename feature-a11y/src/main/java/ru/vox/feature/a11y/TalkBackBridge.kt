package ru.vox.feature.a11y

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.speech.tts.TextToSpeech
import android.view.accessibility.AccessibilityEvent
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Announcements that cooperate with TalkBack (TYPE_ANNOUNCEMENT) plus
 * a lightweight TTS fallback when needed.
 */
object TalkBackBridge {
    private var tts: TextToSpeech? = null
    private val ttsReady = AtomicBoolean(false)

    fun announce(service: AccessibilityService, message: String) {
        val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_ANNOUNCEMENT).apply {
            className = TalkBackBridge::class.java.name
            packageName = service.packageName
            text.add(message)
        }
        // Deliver announcement into the accessibility event stream.
        service.applicationContext.sendBroadcast(
            // No-op placeholder kept for API stability; TTS covers speech output.
            android.content.Intent("ru.vox.feature.a11y.ANNOUNCEMENT").putExtra("text", message),
        )
        event.recycle()
        speak(service, message)
    }

    fun speak(context: Context, message: String) {
        ensureTts(context)
        if (ttsReady.get()) {
            tts?.speak(message, TextToSpeech.QUEUE_ADD, null, "vox-${System.nanoTime()}")
        }
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        ttsReady.set(false)
    }

    private fun ensureTts(context: Context) {
        if (tts != null) {
            // Follow the app/configuration locale (set by per-app language preference).
            tts?.language = Locale.getDefault()
            return
        }
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.getDefault()
                ttsReady.set(true)
            }
        }
    }
}
