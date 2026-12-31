package ru.vox.core.data.storage

/**
 * Explicit local-store load lifecycle for startup and retryable UI.
 *
 * Failed loads MUST NOT replace already-published data with an empty snapshot.
 */
sealed class StorageLoadState {
    data object Loading : StorageLoadState()

    data object Ready : StorageLoadState()

    /**
     * @param kind Exception simple class name only — never a message that may quote payload.
     * @param recoverable When true, UI SHOULD expose retry.
     */
    data class Failed(val kind: String, val recoverable: Boolean = true) : StorageLoadState()
}
