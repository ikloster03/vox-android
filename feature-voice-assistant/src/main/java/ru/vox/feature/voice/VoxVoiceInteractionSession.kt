package ru.vox.feature.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.service.voice.VoiceInteractionSession
import android.view.WindowManager
import ru.vox.core.audio.AudioFocusController
import ru.vox.core.debug.VoxDebugLog

/**
 * Voice interaction session shown on assistant invocation.
 * Uses FLAG_NOT_TOUCH_MODAL | FLAG_NOT_FOCUSABLE so TalkBack gestures keep working.
 * Delegates the visible UI to the dedicated assistant overlay activity, then hides
 * itself to avoid a double-overlay conflict.
 */
class VoxVoiceInteractionSession(
    context: Context,
) : VoiceInteractionSession(context) {

    private val audioFocusController = AudioFocusController(context)
    private var toneGenerator: ToneGenerator? = null

    override fun onCreate() {
        super.onCreate()
        VoxDebugLog.i(TAG, "onCreate")
        window.window?.addFlags(
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        )
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        VoxDebugLog.i(TAG, "onShow flags=$showFlags")
        audioFocusController.requestExclusive()
        performHapticClick()
        playStartCue()
        launchAssistantOverlay()
    }

    override fun onHide() {
        // Overlay owns STT; session must still drop exclusive audio focus immediately.
        VoxDebugLog.i(TAG, "onHide STT: stop reason=voice-session-hide")
        audioFocusController.abandon()
        super.onHide()
    }

    override fun onDestroy() {
        VoxDebugLog.i(TAG, "onDestroy STT: stop reason=voice-session-destroy")
        audioFocusController.abandon()
        runCatching { toneGenerator?.release() }
        toneGenerator = null
        super.onDestroy()
    }

    private fun launchAssistantOverlay() {
        val intent = Intent().setClassName(
            context.packageName,
            AssistFallbackActivity.OVERLAY_ACTIVITY_CLASS,
        ).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP,
            )
            putExtra(AssistFallbackActivity.EXTRA_FROM_ASSIST, true)
            // Unique id so singleTask overlay always receives onNewIntent + remounts.
            putExtra(
                AssistFallbackActivity.EXTRA_INVOCATION_ID,
                SystemClock.elapsedRealtimeNanos(),
            )
        }
        val launched = runCatching {
            startAssistantActivity(intent)
            true
        }.getOrDefault(false)
        if (!launched) {
            runCatching { context.startActivity(intent) }
        }
        // Avoid stacking the system voice session UI on top of the Compose overlay.
        hide()
    }

    private fun performHapticClick() {
        val vibrator = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            val manager = context.getSystemService(VibratorManager::class.java)
            manager?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
        vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
    }

    private fun playStartCue() {
        runCatching {
            val generator = toneGenerator
                ?: ToneGenerator(AudioManager.STREAM_MUSIC, 60).also { toneGenerator = it }
            generator.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
        }
    }

    companion object {
        private const val TAG = "VoiceSession"
    }
}
