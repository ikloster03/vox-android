package ru.vox.assistant.data

/**
 * Result of a Plan mutation that must commit to disk before becoming visible.
 *
 * [NotFound] and [PersistFailed] are distinct so callers can tell «missing row»
 * from «row exists but the save did not commit».
 */
sealed class PlanMutationResult<out T> {
    data class Ok<T>(val value: T) : PlanMutationResult<T>()

    data object NotFound : PlanMutationResult<Nothing>()

    /**
     * Id still exists but title/details no longer match the consent snapshot.
     * Callers must change nothing and ask the user to select again.
     */
    data object Stale : PlanMutationResult<Nothing>()

    /**
     * @param kind Exception simple class name only — never a message that may quote JSON.
     */
    data class PersistFailed(val kind: String) : PlanMutationResult<Nothing>()

    val isOk: Boolean get() = this is Ok

    fun getOrNull(): T? = (this as? Ok)?.value

    fun requireOk(): T = when (this) {
        is Ok -> value
        NotFound -> error("PlanMutationResult.NotFound")
        Stale -> error("PlanMutationResult.Stale")
        is PersistFailed -> error("PlanMutationResult.PersistFailed kind=$kind")
    }
}

/**
 * Startup / reload health of the Plan files.
 * Visible list is published only from a committed snapshot (or empty first run).
 */
sealed class PlanLoadHealth {
    /** Startup / explicit reload in progress; prior snapshot (if any) is kept. */
    data object Loading : PlanLoadHealth()

    /** Primary was valid (including legitimate empty list), or first run with no files. */
    data object Ok : PlanLoadHealth()

    /** Primary was corrupt/missing; backup was valid and became the committed snapshot. */
    data object RestoredFromBackup : PlanLoadHealth()

    /**
     * Primary could not be read due to a temporary I/O error (not treated as corrupt).
     * Files are left untouched; visible list stays empty until a later successful load.
     */
    data class IoError(val kind: String) : PlanLoadHealth()

    /**
     * Primary and backup are both missing-as-corrupt or undecodable.
     * Files are left for recovery; the next successful write quarantines them first.
     */
    data object Unrecoverable : PlanLoadHealth()
}
