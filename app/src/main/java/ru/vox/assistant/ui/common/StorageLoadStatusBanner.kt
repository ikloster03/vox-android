package ru.vox.assistant.ui.common

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.vox.assistant.R
import ru.vox.core.data.storage.StorageLoadState

/** TalkBack-friendly loading / recoverable failure strip for deferred store loads. */
@Composable
fun StorageLoadStatusBanner(state: StorageLoadState, onRetry: () -> Unit) {
    when (state) {
        StorageLoadState.Loading -> {
            val loading = stringResource(R.string.storage_loading)
            Text(
                text = loading,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .semantics {
                        contentDescription = loading
                        liveRegion = LiveRegionMode.Polite
                    },
            )
            CircularProgressIndicator(
                modifier = Modifier
                    .padding(start = 16.dp)
                    .semantics { contentDescription = loading },
            )
        }
        is StorageLoadState.Failed -> {
            val err = stringResource(R.string.storage_load_error)
            val retry = stringResource(R.string.storage_retry)
            Text(
                text = err,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .semantics {
                        contentDescription = err
                        liveRegion = LiveRegionMode.Assertive
                    },
            )
            TextButton(
                onClick = onRetry,
                modifier = Modifier
                    .padding(horizontal = 8.dp)
                    .semantics { contentDescription = retry },
            ) {
                Text(retry)
            }
        }
        StorageLoadState.Ready -> Unit
    }
}
