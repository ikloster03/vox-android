package ru.vox.assistant.ui.notes

import android.content.Context

/** Persists the last-opened note id for the Pure Writer Notes tab. */
class NotesLastOpenedStore(
    context: Context,
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun getLastOpenedNoteId(): Long? {
        if (!prefs.contains(KEY_NOTE_ID)) return null
        val id = prefs.getLong(KEY_NOTE_ID, -1L)
        return id.takeIf { it >= 0L }
    }

    fun setLastOpenedNoteId(id: Long?) {
        prefs.edit().apply {
            if (id == null) remove(KEY_NOTE_ID) else putLong(KEY_NOTE_ID, id)
        }.apply()
    }

    companion object {
        private const val PREFS = "vox_notes_ui"
        private const val KEY_NOTE_ID = "last_opened_note_id"
    }
}
