package ru.vox.feature.voice

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import ru.vox.core.audio.AudioFocusController

/**
 * Fallback entry for [Intent.ACTION_ASSIST] / [Intent.ACTION_VOICE_COMMAND]
 * when the full VoiceInteractionService path is unavailable.
 *
 * Hosts a translucent theme and immediately delegates to the dedicated
 * assistant overlay activity in :app so the main settings UI is not shown.
 */
class AssistFallbackActivity : Activity() {

    private var audioFocusController: AudioFocusController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        audioFocusController = AudioFocusController(this).also { it.requestExclusive() }
        performHapticClick()

        val launch = Intent().setClassName(packageName, OVERLAY_ACTIVITY_CLASS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_FROM_ASSIST, true)
            action = intent?.action
        }
        runCatching { startActivity(launch) }
        finish()
    }

    override fun onDestroy() {
        audioFocusController?.abandon()
        super.onDestroy()
    }

    private fun performHapticClick() {
        val vibrator = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(VIBRATOR_SERVICE) as? Vibrator
        }
        vibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
    }

    companion object {
        const val EXTRA_FROM_ASSIST = "ru.vox.feature.voice.FROM_ASSIST"
        const val OVERLAY_ACTIVITY_CLASS =
            "ru.vox.assistant.ui.assistant.AssistantOverlayActivity"
    }
}
