package ru.vox.feature.voice

import android.content.Intent
import android.os.Bundle
import android.os.RemoteException
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * Minimal [RecognitionService] required by AOSP [android.service.voice.VoiceInteractionServiceInfo].
 *
 * Without `android:recognitionService` in the voice-interaction meta-data, RoleManager may show
 * Vox in the assistant picker but reset «Цифровой помощник» back to «Нет» on Android 12–15 / HyperOS.
 *
 * Real STT is handled by `:core-audio-stt` / the voice interaction session, not this stub.
 */
class VoxRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent, listener: Callback) {
        try {
            listener.readyForSpeech(Bundle())
            listener.error(SpeechRecognizer.ERROR_CLIENT)
        } catch (_: RemoteException) {
            // Client binder already gone.
        }
    }

    override fun onCancel(listener: Callback) {
        // No active recognition session to cancel.
    }

    override fun onStopListening(listener: Callback) {
        // No active recognition session to stop.
    }
}
