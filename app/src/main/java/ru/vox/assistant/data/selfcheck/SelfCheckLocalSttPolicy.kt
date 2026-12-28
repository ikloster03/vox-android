package ru.vox.assistant.data.selfcheck

import ru.vox.core.debug.SelfCheckStatus

/**
 * Pure status/note policy for the Local STT Self-Check step.
 * Probes MUST NOT leave the microphone open; notes stay PII-free.
 */
object SelfCheckLocalSttPolicy {

    data class Outcome(
        val status: SelfCheckStatus,
        val note: String,
    )

    fun notDownloaded(activeStt: String): Outcome =
        Outcome(
            SelfCheckStatus.SKIP,
            "reason=not_downloaded activeStt=${slug(activeStt)}",
        )

    fun fileInvalid(modelSlug: String, engineId: String, errorClass: String = "file_invalid"): Outcome =
        Outcome(
            SelfCheckStatus.FAIL,
            "reason=file_invalid error=${slug(errorClass)} model=${slug(modelSlug)} engine=${slug(engineId)}",
        )

    fun runtimeNotReady(
        modelSlug: String,
        engineId: String,
        initMs: Long,
    ): Outcome =
        Outcome(
            SelfCheckStatus.WARN,
            "files=ok runtime=not_ready model=${slug(modelSlug)} engine=${slug(engineId)} initMs=${initMs.coerceAtLeast(0L)}",
        )

    fun success(
        modelSlug: String,
        engineId: String,
        initMs: Long,
    ): Outcome =
        Outcome(
            SelfCheckStatus.PASS,
            "engine=${slug(engineId)} model=${slug(modelSlug)} initMs=${initMs.coerceAtLeast(0L)}",
        )

    fun initFailed(
        modelSlug: String,
        engineId: String,
        errorClass: String,
    ): Outcome =
        Outcome(
            SelfCheckStatus.FAIL,
            "reason=init_failed error=${slug(errorClass)} model=${slug(modelSlug)} engine=${slug(engineId)}",
        )

    private fun slug(value: String): String {
        val trimmed = value.trim()
        return if (trimmed.isEmpty()) "none" else trimmed.take(64)
    }
}
