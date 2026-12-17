package ru.vox.feature.voice

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import ru.vox.core.audio.AudioFocusController

/**
 * Fallback entry for [Intent.ACTION_ASSIST] when the full
 * VoiceInteractionService path is unavailable.
 */
class AssistFallbackActivity : Activity() {

    private var audioFocusController: AudioFocusController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        audioFocusController = AudioFocusController(this).also { it.requestExclusive() }
        performHapticClick()

        // Forward into the main app test/command surface when present.
        val launch = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(EXTRA_FROM_ASSIST, true)
        }
        if (launch != null) {
            startActivity(launch)
        }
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
    }
}
