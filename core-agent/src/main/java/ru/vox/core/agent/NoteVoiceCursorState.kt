package ru.vox.core.agent

/**
 * Per-session voice cursor for reading and editing notes paragraph-by-paragraph.
 */
class NoteVoiceCursorState {
    @Volatile
    private var activeNoteId: Long? = null

    @Volatile
    private var paragraphIndex: Int = DEFAULT_PARAGRAPH_INDEX

    private val lock = Any()

    fun open(noteId: Long) {
        synchronized(lock) {
            activeNoteId = noteId
            paragraphIndex = DEFAULT_PARAGRAPH_INDEX
        }
    }

    fun reset() {
        synchronized(lock) {
            activeNoteId = null
            paragraphIndex = DEFAULT_PARAGRAPH_INDEX
        }
    }

    fun setParagraph(index: Int) {
        synchronized(lock) {
            paragraphIndex = index.coerceAtLeast(1)
        }
    }

    fun getActiveNoteId(): Long? = activeNoteId

    fun getParagraphIndex(): Int = paragraphIndex

    companion object {
        const val DEFAULT_PARAGRAPH_INDEX = 1
    }
}