package ru.vox.core.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import ru.vox.core.debug.VoxDebugLog

/**
 * Requests [AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE] so TalkBack
 * pauses speech while the assistant is recording.
 *
 * Exclusive focus does not block microphone capture for SpeechRecognizer;
 * it only ducks/pauses other players. Grant/deny is logged for diagnostics.
 */
class AudioFocusController(
    context: Context,
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    @Volatile
    var hasFocus: Boolean = false
        private set

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
            -> {
                hasFocus = false
                VoxDebugLog.d(TAG, "focus lost change=$change")
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasFocus = true
                VoxDebugLog.d(TAG, "focus regained")
            }
        }
    }

    private val focusRequest: AudioFocusRequest =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setOnAudioFocusChangeListener(focusChangeListener)
            .setAcceptsDelayedFocusGain(false)
            .build()

    fun requestExclusive(): Boolean {
        val result = audioManager.requestAudioFocus(focusRequest)
        hasFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        VoxDebugLog.i(TAG, "requestExclusive result=$result granted=$hasFocus")
        return hasFocus
    }

    fun abandon() {
        audioManager.abandonAudioFocusRequest(focusRequest)
        hasFocus = false
    }

    companion object {
        private const val TAG = "AudioFocus"
    }
}
