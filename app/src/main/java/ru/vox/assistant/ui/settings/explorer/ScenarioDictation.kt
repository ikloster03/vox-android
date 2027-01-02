package ru.vox.assistant.ui.settings.explorer

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.ui.assistant.SttListenGate
import ru.vox.assistant.ui.components.CompactActionIconButton
import ru.vox.core.audio.SttEngine
import ru.vox.core.audio.SttListener
import ru.vox.core.debug.VoxDebugLog

/** One-shot dictation for a scenario field. The mic is released after each phrase. */
@Stable
class ScenarioDictation internal constructor() {
    var activeField by mutableStateOf<String?>(null)
        internal set
    var status by mutableStateOf("")
        internal set
    internal var toggleImpl: (String, (String) -> Unit) -> Unit = { _, _ -> }
    internal var stopImpl: (String) -> Unit = {}

    fun toggle(field: String, onText: (String) -> Unit) = toggleImpl(field, onText)

    fun stop(reason: String) = stopImpl(reason)
}

@Composable
fun rememberScenarioDictation(): ScenarioDictation {
    val context = LocalContext.current
    val runtime = (context.applicationContext as ru.vox.assistant.VoxApp).runtime
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val dictation = remember { ScenarioDictation() }
    val gate = remember { SttListenGate() }
    val engineHolder = remember(runtime) { arrayOfNulls<SttEngine>(1) }

    fun release(reason: String) {
        gate.invalidate(reason)
        dictation.activeField = null
        val engine = engineHolder[0] ?: return
        try {
            engine.stopListening()
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "stop failed: ${t.stackTraceToString()}")
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        dictation.status = context.getString(if (granted) R.string.chat_mic_granted else R.string.chat_mic_denied)
    }

    dictation.stopImpl = { reason ->
        if (dictation.activeField != null) {
            release(reason)
            dictation.status = ""
        }
    }
    dictation.toggleImpl = toggle@{ field, onText ->
        val wasActive = dictation.activeField == field
        release("scenario-toggle")
        if (wasActive) {
            dictation.status = ""
            return@toggle
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            permission.launch(Manifest.permission.RECORD_AUDIO)
            return@toggle
        }
        val engine = engineHolder[0] ?: runtime.host?.createStt(context)?.also {
            engineHolder[0] = it
        }
        if (engine == null) {
            dictation.status = context.getString(R.string.chat_stt_unavailable)
            return@toggle
        }
        runtime.agentSession?.stopSpeaking()
        val token = gate.begin("scenario-dictation")
        dictation.activeField = field
        dictation.status = context.getString(R.string.chat_status_listening)
        scope.launch {
            if (!gate.shouldAccept(token)) return@launch
            engine.startListening(object : SttListener {
                override fun onPartialResult(text: String) = Unit

                override fun onFinalResult(text: String) {
                    scope.launch {
                        if (!gate.shouldAccept(token)) return@launch
                        release("scenario-final")
                        dictation.status = ""
                        if (text.isNotBlank()) onText(text.trim())
                    }
                }

                override fun onError(message: String) {
                    scope.launch {
                        if (!gate.shouldAccept(token)) return@launch
                        release("scenario-error")
                        VoxDebugLog.w(TAG, "dictation error: $message")
                        dictation.status = context.getString(
                            R.string.settings_scenarios_voice_error,
                        )
                    }
                }
            })
        }
    }

    DisposableEffect(lifecycleOwner, runtime) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                release("scenario-${event.name.lowercase()}")
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            release("scenario-dispose")
            try {
                engineHolder[0]?.destroy()
            } catch (t: Throwable) {
                VoxDebugLog.e(TAG, "destroy failed: ${t.stackTraceToString()}")
            }
            engineHolder[0] = null
        }
    }
    return dictation
}

@Composable
fun ScenarioDictationButton(
    dictation: ScenarioDictation,
    field: String,
    fieldLabel: String,
    onText: (String) -> Unit,
) {
    val active = dictation.activeField == field
    CompactActionIconButton(
        icon = if (active) Icons.Rounded.Stop else Icons.Rounded.Mic,
        contentDescription = stringResource(
            if (active) {
                R.string.settings_scenarios_voice_stop
            } else {
                R.string.settings_scenarios_voice_start
            },
            fieldLabel,
        ),
        onClick = { dictation.toggle(field, onText) },
    )
}

@Composable
fun ScenarioDictationStatus(dictation: ScenarioDictation) {
    if (dictation.status.isBlank()) return
    Text(
        text = dictation.status,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

private const val TAG = "ScenarioDictation"
