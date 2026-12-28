package ru.vox.assistant.data.selfcheck

import ru.vox.core.debug.SelfCheckStatus

/**
 * Pure status/note policy for the On-device LLM Self-Check smoke step.
 * Never embeds raw prompt or response text.
 */
object SelfCheckOnDeviceLlmPolicy {
    const val SMOKE_TIMEOUT_MS = 20_000L
    const val SMOKE_MAX_TOKENS = 64
    const val SMOKE_PROMPT_EN = "Reply with OK"
    const val SMOKE_PROMPT_RU = "Ответь одним словом: OK"

    data class Outcome(
        val status: SelfCheckStatus,
        val note: String,
    )

    fun notDownloaded(): Outcome =
        Outcome(SelfCheckStatus.SKIP, "reason=not_downloaded downloaded=0")

    fun fileMissing(modelSlug: String, engineId: String): Outcome =
        Outcome(
            SelfCheckStatus.FAIL,
            "reason=file_missing model=${slug(modelSlug)} engine=${slug(engineId)}",
        )

    fun success(
        modelSlug: String,
        engineId: String,
        latencyMs: Long,
        responseLen: Int,
    ): Outcome {
        val len = responseLen.coerceAtLeast(0)
        val status = if (len > 0) SelfCheckStatus.PASS else SelfCheckStatus.FAIL
        val reason = if (len > 0) null else "reason=empty_response"
        return Outcome(
            status = status,
            note = buildString {
                if (reason != null) append(reason).append(' ')
                append("model=").append(slug(modelSlug))
                append(" engine=").append(slug(engineId))
                append(" latencyMs=").append(latencyMs.coerceAtLeast(0L))
                append(" responseLen=").append(len)
            },
        )
    }

    fun failure(
        modelSlug: String,
        engineId: String,
        errorClass: String,
        timedOut: Boolean = false,
    ): Outcome {
        val reason = if (timedOut) "timeout" else "inference_error"
        return Outcome(
            SelfCheckStatus.FAIL,
            "reason=$reason error=${slug(errorClass)} model=${slug(modelSlug)} engine=${slug(engineId)}",
        )
    }

    fun smokePrompt(localeTag: String): String =
        if (localeTag.startsWith("ru", ignoreCase = true)) SMOKE_PROMPT_RU else SMOKE_PROMPT_EN

    private fun slug(value: String): String {
        val trimmed = value.trim()
        return if (trimmed.isEmpty()) "none" else trimmed.take(64)
    }
}
