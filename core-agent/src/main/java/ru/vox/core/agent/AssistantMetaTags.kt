package ru.vox.core.agent

/**
 * Meta tags that must never be sent to the LLM as assistant content templates
 * and must never be shown to the user / spoken via TTS.
 *
 * DeepSeek learned to copy `[tools_used: …]` from chat history into plain text
 * with `tools=[]`, which made the agent claim fake device actions.
 */
object AssistantMetaTags {

    private val TOOLS_USED = Regex(
        """\[tools_used:[^\]]*\]""",
        setOf(RegexOption.IGNORE_CASE),
    )
    private val PAST_ACTION = Regex(
        """\[past_action_completed[^\]]*\]""",
        setOf(RegexOption.IGNORE_CASE),
    )
    private val EXTRA_BLANK_LINES = Regex("""\n{3,}""")

    fun containsMetaTags(text: String): Boolean =
        TOOLS_USED.containsMatchIn(text) || PAST_ACTION.containsMatchIn(text)

    /** Strip hallucinated / legacy meta tags from assistant-facing text. */
    fun strip(text: String): String {
        if (text.isEmpty()) return text
        return text
            .replace(TOOLS_USED, "")
            .replace(PAST_ACTION, "")
            .replace(EXTRA_BLANK_LINES, "\n\n")
            .trim()
    }
}
