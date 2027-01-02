package ru.vox.assistant.ui.assistant

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import ru.vox.assistant.VoxApp
import ru.vox.assistant.i18n.AppLocaleController
import ru.vox.assistant.i18n.LanguagePreferences
import ru.vox.assistant.ui.theme.VoxTheme
import ru.vox.core.audio.AudioFocusController
import ru.vox.core.debug.VoxDebugLog

internal data class OverlayHost(val runtime: AssistRuntime, val restoring: Boolean, val id: Long)

internal val LocalOverlayHost = staticCompositionLocalOf<OverlayHost> {
    error("Assistant overlay requires an attached host")
}

/**
 * Dedicated translucent assistant overlay launched from Digital Assistant /
 * ACTION_ASSIST / VoiceInteractionSession — not the main settings app.
 *
 * [launchMode] is `singleTask`; re-invocation (long-press) delivers [onNewIntent]
 * with a fresh [EXTRA_INVOCATION_ID] so Compose remounts and listening restarts.
 */
class AssistantOverlayActivity : ComponentActivity() {

    private var audioFocusController: AudioFocusController? = null
    private val sessionId = MutableStateFlow(0L)
    private var lastInvocationId: Long = 0L

    /** `true` = barge-in (stop TTS + STT); `false` = background only (STT). */
    @Volatile
    private var stopMedia: ((bargeIn: Boolean) -> Unit)? = null

    override fun attachBaseContext(newBase: Context) {
        val app = newBase.applicationContext
        val wrapped = if (app is VoxApp && app.hasLanguagePreferences()) {
            AppLocaleController.wrapContext(newBase, app.languagePreferences.load())
        } else {
            AppLocaleController.wrapContext(newBase, LanguagePreferences(newBase).load())
        }
        super.attachBaseContext(wrapped)
    }

    private lateinit var boundRuntime: AssistRuntime
    private var detach: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        boundRuntime = (application as VoxApp).runtime
        detach = boundRuntime.resources.attach {
            stopActiveMedia(bargeIn = false)
            finish()
        }
        ru.vox.feature.a11y.VoxAccessibilityService.instance?.captureSnapshotNow()
        val invocationId = savedInstanceState?.getLong("overlayInvocationId")
            ?: readInvocationId(intent)
        lastInvocationId = invocationId
        sessionId.value = invocationId
        VoxDebugLog.i(
            TAG,
            "onCreate fromAssist=${intent?.getBooleanExtra(EXTRA_FROM_ASSIST, false)} " +
                "invocationId=$invocationId",
        )
        enableEdgeToEdge()
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    finishCleanly()
                }
            },
        )
        audioFocusController = AudioFocusController(this).also { it.requestExclusive() }
        performHapticClick()
        setContent {
            val id by sessionId.collectAsState()
            // Match the fixed dark sheet and scrim in AssistantOverlayScreen.
            VoxTheme(dark = true) {
                key(id) {
                    val restoring = savedInstanceState != null && id == invocationId
                    val host = OverlayHost(boundRuntime, restoring, id)
                    CompositionLocalProvider(LocalOverlayHost provides host) {
                        AssistantOverlayScreen(
                            onDismiss = { finishCleanly() },
                            onBindStopMedia = { stopper -> stopMedia = stopper },
                            bargeInOnStart = !restoring,
                        )
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putLong("overlayInvocationId", lastInvocationId)
        super.onSaveInstanceState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val extraId = intent.getLongExtra(EXTRA_INVOCATION_ID, 0L)
        var invocationId = OverlaySessionController.resolveInvocationId(
            extraId,
            SystemClock.elapsedRealtimeNanos(),
        )
        // Guarantee a new Compose key so listening remounts even if extras collide.
        if (!OverlaySessionController.shouldRestartSession(lastInvocationId, invocationId)) {
            invocationId = SystemClock.elapsedRealtimeNanos()
        }
        VoxDebugLog.i(
            TAG,
            "onNewIntent fromAssist=${intent.getBooleanExtra(EXTRA_FROM_ASSIST, false)} " +
                "invocationId=$invocationId last=$lastInvocationId",
        )
        // Re-invoke must barge-in: stop TTS before Compose remounts and starts STT.
        stopActiveMedia(bargeIn = true)
        audioFocusController?.requestExclusive()
        performHapticClick()
        lastInvocationId = invocationId
        sessionId.value = invocationId
    }

    override fun onStop() {
        // open_app / dialer push this activity to background. Only stop STT if it is
        // actively listening — never cancel the application-scoped ReAct job or TTS.
        VoxDebugLog.i(TAG, "onStop")
        stopActiveMedia(bargeIn = false)
        super.onStop()
    }

    override fun onDestroy() {
        VoxDebugLog.i(TAG, "onDestroy")
        stopActiveMedia(bargeIn = false)
        stopMedia = null
        audioFocusController?.abandon()
        audioFocusController = null
        detach?.invoke()
        detach = null
        super.onDestroy()
    }

    /**
     * Explicit user dismiss (Закрыть / X / Back) — cancel the app-scoped agent and
     * clear orphaned ActionOverlay. Must NOT be called from [onStop]: backgrounding
     * for dialer / open_app must leave UI automation running.
     */
    private fun finishCleanly() {
        stopActiveMedia(bargeIn = true)
        boundRuntime.dismissAssistant()
        finish()
    }

    private fun stopActiveMedia(bargeIn: Boolean) {
        runCatching { stopMedia?.invoke(bargeIn) }
    }

    private fun readInvocationId(intent: Intent?): Long {
        val extra = intent?.getLongExtra(EXTRA_INVOCATION_ID, 0L) ?: 0L
        return OverlaySessionController.resolveInvocationId(
            extra,
            SystemClock.elapsedRealtimeNanos(),
        )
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
        const val EXTRA_INVOCATION_ID = "ru.vox.assistant.INVOCATION_ID"
    }
}
