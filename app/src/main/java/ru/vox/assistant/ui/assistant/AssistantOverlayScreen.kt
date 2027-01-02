package ru.vox.assistant.ui.assistant

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import ru.vox.assistant.R

private val ScrimColor = Color(0xCC000000)
private val SheetColor = Color(0xFF0B1C17)
private val MicPulse = Color(0xFF3DDC97)

enum class AssistUiPhase {
    NeedMicPermission,
    Listening,
    Thinking,
    Executing,
    Response,
    Confirmation,
}

@Composable
fun AssistantOverlayScreen(
    onDismiss: () -> Unit,
    onBindStopMedia: (((bargeIn: Boolean) -> Unit) -> Unit)? = null,
    /** When true (new assist session), stop TTS then start a single clean STT. */
    bargeInOnStart: Boolean = false,
) {
    val context = LocalContext.current
    val host = LocalOverlayHost.current
    val owner = LocalLifecycleOwner.current
    val model: AssistantScreenViewModel = viewModel()
    val state by model.state(host.runtime).collectAsStateWithLifecycle()
    val (
        phase, partial, userPhrase, responseText, confirmationSummary, statusLine,
        busy, textMode, typedCommand,
    ) = state
    val keyboardController = LocalSoftwareKeyboardController.current
    val textFieldFocus = remember { FocusRequester() }
    val bodyScroll = rememberScrollState()
    DisposableEffect(host, owner, model) {
        val adapter = AssistantHostAdapter(context, owner, host, bargeInOnStart, onDismiss)
        model.bind(adapter)
        onBindStopMedia?.invoke(adapter::stop)
        onDispose {
            model.unbind(adapter)
            onBindStopMedia?.invoke { }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> model.dispatch(AssistantEvent.Permission(granted)) }

    fun submitTypedCommand() {
        keyboardController?.hide()
        model.dispatch(AssistantEvent.Submit)
    }

    LaunchedEffect(textMode) {
        if (textMode) {
            delay(64)
            textFieldFocus.requestFocus()
        }
    }

    val confirmToken = stringResource(R.string.assist_confirm_token)
    val cancelToken = stringResource(R.string.assist_cancel_token)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimColor)
            .clickable(onClick = onDismiss)
            .semantics { contentDescription = context.getString(R.string.assist_a11y_scrim) },
    ) {
        // Inset the layout bounds first so fillMaxHeight is a fraction of the space
        // above the keyboard — not of the full screen with the field collapsed to 0 px.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.ime
                        .union(WindowInsets.navigationBars)
                        .union(WindowInsets.statusBars),
                ),
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .then(
                        if (textMode) {
                            Modifier.fillMaxHeight(0.92f)
                        } else {
                            Modifier.fillMaxHeight(0.78f)
                        },
                    )
                    .background(SheetColor, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .clickable(onClick = {})
                    .semantics {
                        contentDescription = context.getString(R.string.assist_a11y_panel)
                    },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MicPulse,
                        modifier = Modifier.semantics {
                            heading()
                            contentDescription = context.getString(R.string.assist_a11y_heading)
                        },
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.semantics {
                            contentDescription = context.getString(R.string.assist_a11y_close)
                        },
                    ) {
                        Text(
                            "✕",
                            color = Color(0xFFE7F6EF),
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                }

                val fallbackStatus = when (phase) {
                    AssistUiPhase.Listening -> stringResource(R.string.assist_listening)
                    AssistUiPhase.Thinking -> stringResource(R.string.assist_thinking)
                    AssistUiPhase.Executing -> stringResource(R.string.assist_executing)
                    AssistUiPhase.NeedMicPermission -> stringResource(
                        R.string.assist_mic_permission_title,
                    )
                    AssistUiPhase.Confirmation -> stringResource(R.string.assist_confirm_title)
                    AssistUiPhase.Response -> stringResource(R.string.status_ok)
                }
                val displayedStatus = statusLine.ifBlank { fallbackStatus }
                Text(
                    text = displayedStatus,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFFE7F6EF),
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .semantics {
                            liveRegion = LiveRegionMode.Assertive
                            contentDescription = if (statusLine.isNotBlank()) {
                                context.getString(R.string.assist_a11y_status, statusLine)
                            } else {
                                displayedStatus.ifBlank {
                                    context.getString(R.string.assist_a11y_status_fallback)
                                }
                            }
                        },
                )

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(bodyScroll),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (phase) {
                        AssistUiPhase.NeedMicPermission -> {
                            Text(
                                text = stringResource(R.string.assist_mic_permission_body),
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color(0xFFB7D7C8),
                            )
                            Button(
                                onClick = {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics {
                                        contentDescription =
                                            context.getString(R.string.assist_a11y_mic_permission)
                                    },
                            ) {
                                Text(stringResource(R.string.assist_mic_permission_button))
                            }
                        }

                        AssistUiPhase.Listening -> {
                            // Hide the large mic pulse in text mode — frees space above the keyboard.
                            if (!textMode) {
                                PulsingMic()
                            }
                            if (partial.isNotBlank()) {
                                Text(
                                    text = partial,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = Color(0xFFE7F6EF),
                                    modifier = Modifier.semantics {
                                        liveRegion = LiveRegionMode.Polite
                                        contentDescription = context.getString(
                                            R.string.assist_a11y_partial,
                                            partial,
                                        )
                                    },
                                )
                            }
                        }

                        AssistUiPhase.Thinking, AssistUiPhase.Executing -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    color = MicPulse,
                                    strokeWidth = 3.dp,
                                )
                                Text(
                                    text = userPhrase,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = Color(0xFFE7F6EF),
                                )
                            }
                        }

                        AssistUiPhase.Confirmation -> {
                            Text(
                                text = confirmationSummary.orEmpty(),
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color(0xFFE7F6EF),
                                modifier = Modifier.semantics {
                                    liveRegion = LiveRegionMode.Assertive
                                    contentDescription = context.getString(
                                        R.string.assist_a11y_confirm_needed,
                                        confirmationSummary.orEmpty(),
                                    )
                                },
                            )
                            if (partial.isNotBlank()) {
                                Text(
                                    text = partial,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFFB7D7C8),
                                )
                            }
                        }

                        AssistUiPhase.Response -> {
                            Text(
                                text = stringResource(R.string.assist_response),
                                style = MaterialTheme.typography.titleMedium,
                                color = MicPulse,
                                modifier = Modifier.semantics { heading() },
                            )
                            Text(
                                text = responseText,
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color(0xFFE7F6EF),
                                modifier = Modifier.semantics {
                                    liveRegion = LiveRegionMode.Assertive
                                    contentDescription = context.getString(
                                        R.string.assist_a11y_response,
                                        responseText,
                                    )
                                },
                            )
                        }
                    }
                }

                if (textMode) {
                    // Priority block pinned above the keyboard: field + Send must stay visible.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 132.dp)
                            .padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = {
                                    keyboardController?.hide()
                                    model.dispatch(AssistantEvent.Voice)
                                },
                                modifier = Modifier.semantics {
                                    contentDescription =
                                        context.getString(R.string.assist_a11y_back_to_voice)
                                },
                            ) {
                                Text(stringResource(R.string.assist_voice_toggle))
                            }
                            if (phase != AssistUiPhase.Response) {
                                TextButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.semantics {
                                        contentDescription =
                                            context.getString(R.string.assist_a11y_close)
                                    },
                                ) {
                                    Text(stringResource(R.string.assist_close))
                                }
                            }
                        }

                        OutlinedTextField(
                            value = typedCommand,
                            onValueChange = { model.dispatch(AssistantEvent.Edit(it)) },
                            label = { Text(stringResource(R.string.assist_type_hint)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { submitTypedCommand() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(textFieldFocus)
                                .semantics {
                                    contentDescription =
                                        context.getString(R.string.assist_a11y_text_field)
                                },
                        )

                        Button(
                            onClick = { submitTypedCommand() },
                            enabled = !busy && typedCommand.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics {
                                    contentDescription =
                                        context.getString(R.string.assist_a11y_send_text)
                                },
                        ) {
                            Text(stringResource(R.string.assist_send_text))
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when (phase) {
                            AssistUiPhase.Confirmation -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            model.dispatch(AssistantEvent.Answer(confirmToken))
                                        },
                                        enabled = !busy,
                                        modifier = Modifier.semantics {
                                            contentDescription =
                                                context.getString(
                                                    R.string.assist_a11y_confirm_action,
                                                )
                                        },
                                    ) {
                                        Text(stringResource(R.string.assist_confirm))
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            model.dispatch(AssistantEvent.Answer(cancelToken))
                                        },
                                        enabled = !busy,
                                        modifier = Modifier.semantics {
                                            contentDescription =
                                                context.getString(
                                                    R.string.assist_a11y_cancel_action,
                                                )
                                        },
                                    ) {
                                        Text(stringResource(R.string.assist_cancel))
                                    }
                                }
                            }
                            AssistUiPhase.Response -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            model.dispatch(AssistantEvent.ListenAgain)
                                        },
                                        modifier = Modifier.semantics {
                                            contentDescription =
                                                context.getString(R.string.assist_a11y_listen_again)
                                        },
                                    ) {
                                        Text(stringResource(R.string.assist_listen_again))
                                    }
                                    OutlinedButton(
                                        onClick = onDismiss,
                                        modifier = Modifier.semantics {
                                            contentDescription =
                                                context.getString(R.string.assist_a11y_close)
                                        },
                                    ) {
                                        Text(stringResource(R.string.assist_close))
                                    }
                                }
                            }
                            else -> Unit
                        }

                        TextButton(
                            onClick = {
                                model.dispatch(AssistantEvent.Type)
                            },
                            modifier = Modifier.semantics {
                                contentDescription =
                                    context.getString(R.string.assist_a11y_type_toggle)
                            },
                        ) {
                            Text(stringResource(R.string.assist_type_toggle))
                        }

                        if (phase != AssistUiPhase.Response) {
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics {
                                        contentDescription =
                                            context.getString(R.string.assist_a11y_close)
                                    },
                            ) {
                                Text(stringResource(R.string.assist_close))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PulsingMic() {
    val transition = rememberInfiniteTransition(label = "micPulse")
    val scale by transition.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(700),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "micScale",
    )
    val listeningIndicatorA11y = stringResource(R.string.assist_a11y_listening_indicator)
    Box(
        modifier = Modifier
            .size(72.dp)
            .scale(scale)
            .background(MicPulse.copy(alpha = 0.25f), CircleShape)
            .semantics {
                contentDescription = listeningIndicatorA11y
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(MicPulse, CircleShape),
        )
    }
}
