package ru.vox.feature.voice

import android.content.Intent
import android.os.Bundle
import android.os.RemoteException
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import android.util.Log
import ru.vox.core.debug.VoxDebugLog

/**
 * Minimal [RecognitionService] required by AOSP [android.service.voice.VoiceInteractionServiceInfo].
 *
 * Without `android:recognitionService` in the voice-interaction meta-data, RoleManager may show
 * Vox in the assistant picker but reset «Цифровой помощник» back to «Нет» on Android 12–15 / HyperOS.
 *
 * Real STT is handled by `:core-audio-stt` / the voice interaction session, not this stub.
 * Vox's own UI must never bind to this service (see [ru.vox.core.audio.AndroidSpeechRecognizerSttEngine]).
 */
class VoxRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent, listener: Callback) {
        val caller = recognizerIntent.getStringExtra(android.speech.RecognizerIntent.EXTRA_CALLING_PACKAGE)
        val msg =
            "External/system bind to VoxRecognitionService stub (caller=$caller) — returning ERROR_CLIENT. " +
                "Vox UI must use an external RecognitionService."
        Log.w(TAG, msg)
        VoxDebugLog.w(TAG, msg)
        try {
            listener.readyForSpeech(Bundle())
            listener.error(SpeechRecognizer.ERROR_CLIENT)
        } catch (_: RemoteException) {
            // Client binder already gone.
        }
    }

    override fun onCancel(listener: Callback) {
        VoxDebugLog.d(TAG, "onCancel")
    }

    override fun onStopListening(listener: Callback) {
        VoxDebugLog.d(TAG, "onStopListening")
    }

    companion object {
        private const val TAG = "VoxRecognitionService"
    }
}
