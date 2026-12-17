package ru.vox.feature.voice

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.service.voice.VoiceInteractionSession
import android.view.WindowManager
import ru.vox.core.audio.AudioFocusController

/**
 * Voice interaction session shown on assistant invocation.
 * Uses FLAG_NOT_TOUCH_MODAL | FLAG_NOT_FOCUSABLE so TalkBack gestures keep working.
 */
class VoxVoiceInteractionSession(
    context: Context,
) : VoiceInteractionSession(context) {

    private val audioFocusController = AudioFocusController(context)
    private var toneGenerator: ToneGenerator? = null

    override fun onCreate() {
        super.onCreate()
        window.window?.addFlags(
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        )
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        audioFocusController.requestExclusive()
        performHapticClick()
        playStartCue()
        // UI hosting / STT kickoff is wired from :app via AssistBridge when present.
    }

    override fun onHide() {
        audioFocusController.abandon()
        super.onHide()
    }

    override fun onDestroy() {
        audioFocusController.abandon()
        runCatching { toneGenerator?.release() }
        toneGenerator = null
        super.onDestroy()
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
}
