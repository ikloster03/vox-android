package ru.vox.assistant.data

/**
 * Read-only fuzzy Plan lookup. Mutations must use an exact id after a [Unique]
 * (or id-known) resolution — never call this under a write that falls back to
 * the first substring match.
 */
sealed class PlanLookupResult {
    data class Unique(val task: PlanTask) : PlanLookupResult()

    data class Ambiguous(val candidates: List<PlanTask>) : PlanLookupResult()

    data object NotFound : PlanLookupResult()

    /**
     * Store could not be read (IoError after retry). Same class of failure as
     * [PlanMutationResult.PersistFailed] for mutations.
     */
    data class StoreUnreadable(val kind: String) : PlanLookupResult()
}

/**
 * Title + details snapshot shown when the user consented to delete.
 * Compared under the repository lock before committing; status / timestamps
 * are intentionally excluded (see OpenSpec disambiguate-plan-mutations).
 */
data class PlanConsentSnapshot(
    val id: String,
    val title: String,
    val details: String,
) {
    companion object {
        fun of(task: PlanTask): PlanConsentSnapshot =
            PlanConsentSnapshot(id = task.id, title = task.title, details = task.details)
    }

    fun matches(task: PlanTask): Boolean =
        task.id == id && task.title == title && task.details == details
}
