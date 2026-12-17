package ru.vox.assistant.ui.assistant

import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import ru.vox.assistant.ui.theme.VoxTheme
import ru.vox.core.audio.AudioFocusController
import ru.vox.core.debug.VoxDebugLog

/**
 * Dedicated translucent assistant overlay launched from Digital Assistant /
 * ACTION_ASSIST / VoiceInteractionSession — not the main settings app.
 */
class AssistantOverlayActivity : ComponentActivity() {

    private var audioFocusController: AudioFocusController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        VoxDebugLog.i(TAG, "onCreate fromAssist=${intent?.getBooleanExtra(EXTRA_FROM_ASSIST, false)}")
        enableEdgeToEdge()
        audioFocusController = AudioFocusController(this).also { it.requestExclusive() }
        performHapticClick()
        setContent {
            VoxTheme {
                AssistantOverlayScreen(onDismiss = { finish() })
            }
        }
    }

    override fun onDestroy() {
        VoxDebugLog.i(TAG, "onDestroy")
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
        private const val TAG = "Overlay"
        const val EXTRA_FROM_ASSIST = "ru.vox.assistant.FROM_ASSIST"
    }
}
