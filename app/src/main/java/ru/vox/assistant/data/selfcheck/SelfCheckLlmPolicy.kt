package ru.vox.assistant.data.selfcheck

/**
 * Aligns Self-Check LLM stack fields with Diagnostics reporting.
 */
object SelfCheckLlmPolicy {
    const val DEFAULT_ENGINE_ID = "mediapipe-tasks-genai"

    /**
     * Prefer the live shared engine id; otherwise report the configured default
     * (MediaPipe) so unloaded stacks do not look like `engine=none`.
     */
    fun resolveEngineId(liveEngineId: String?): String {
        val live = liveEngineId?.trim().orEmpty()
        return live.ifBlank { DEFAULT_ENGINE_ID }
    }

    /**
     * Active model slug only — never paths or secrets.
     */
    fun resolveActiveModelId(activeModelId: String?): String {
        val id = activeModelId?.trim().orEmpty()
        return id.ifBlank { "none" }
    }
}
