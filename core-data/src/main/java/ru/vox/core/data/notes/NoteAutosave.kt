package ru.vox.core.data.notes

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.vox.core.data.storage.RevisionOrderedWriter
import ru.vox.core.data.storage.StorageDispatchers

/** Keep only pending drafts across editor switches. Never retain a screen or its callbacks. */
class NoteAutosave(
    private val store: VoxNotesStore,
    private val scope: CoroutineScope,
    private val dispatchers: StorageDispatchers,
) {
    data class Text(val title: String, val body: String, val preserve: Boolean)

    private val pending = mutableSetOf<Draft>()

    fun open(note: VoxNote?, notebookId: Long? = null): Draft = synchronized(pending) {
        pending.firstOrNull {
            it.id.value == note?.id && (note != null || it.notebookId == notebookId)
        } ?: Draft(note, notebookId)
    }

    fun forgetDeleted(id: Long) {
        synchronized(pending) {
            pending.removeAll { it.id.value == id }
        }
    }

    inner class Draft internal constructor(note: VoxNote?, val notebookId: Long?) {
        private val savedId = MutableStateFlow(note?.id)
        val id = savedId.asStateFlow()
        private val failed = MutableStateFlow(false)
        val saveFailed = failed.asStateFlow()

        @Volatile
        var text = Text(
            note?.title.orEmpty(),
            note?.content.orEmpty(),
            note?.preserveOriginalText == true,
        )
            private set

        private val writer = RevisionOrderedWriter(
            scope = scope,
            dispatchers = dispatchers,
            onFailure = { revision, _ -> finish(revision, success = false) },
            commit = ::persist,
        )

        val isPending: Boolean get() = synchronized(pending) { this in pending }

        fun edit(value: Text, immediate: Boolean = false) {
            synchronized(pending) {
                text = value
                pending.add(this)
                failed.value = false
                val complete = { revision: Long -> finish(revision, success = true) }
                if (immediate) {
                    writer.submitNow(
                        value,
                        complete,
                    )
                } else {
                    writer.submit(value, onCommitted = complete)
                }
            }
        }

        private fun finish(revision: Long, success: Boolean) {
            synchronized(pending) {
                if (writer.currentRevision != revision) return
                failed.value = !success
                if (success) pending.remove(this)
            }
        }

        private suspend fun persist(value: Text) {
            val current = savedId.value
            if (current == null) {
                savedId.value =
                    store.createNote(value.title, value.body, notebookId, value.preserve).id
            } else {
                val patch = NotePatch(
                    title = value.title,
                    content = OptionalNoteString(value.body),
                    preserveOriginalText = OptionalBool(value.preserve),
                )
                checkNotNull(store.updateNote(current, patch)) { "Note no longer exists" }
            }
        }
    }
}
