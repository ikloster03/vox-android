package ru.vox.assistant.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Test double: delegates to [delegate] but can fail the next write or move.
 */
class ControllablePlanFileSystem(
    private val delegate: PlanFileSystem = RealPlanFileSystem,
) : PlanFileSystem {
    @Volatile
    var failNextWrite: Boolean = false

    @Volatile
    var failNextMove: Boolean = false

    /** When set with [failNextWrite], truncate the write to this many UTF-8 bytes then throw. */
    @Volatile
    var shortWriteBytes: Int? = null

    /** Fail only writes whose path name contains this substring (e.g. ".bak"). */
    @Volatile
    var failWriteNameContains: String? = null

    /** Fail only moves whose target name contains this substring. */
    @Volatile
    var failMoveTargetContains: String? = null

    /** When true, reads of files whose name contains [failReadNameContains] throw. */
    @Volatile
    var failReads: Boolean = false

    @Volatile
    var failReadNameContains: String? = null

    /** When true, delete of files whose name contains [failDeleteNameContains] fails. */
    @Volatile
    var failDeleteNameContains: String? = null

    override fun exists(file: File): Boolean = delegate.exists(file)

    override fun readUtf8(file: File): String {
        val filter = failReadNameContains
        if (failReads && filter != null && file.name == filter) {
            throw IOException("injected read failure")
        }
        return delegate.readUtf8(file)
    }

    override fun writeUtf8Sync(file: File, content: String) {
        val nameFilter = failWriteNameContains
        if (nameFilter != null && file.name.contains(nameFilter)) {
            failWriteNameContains = null
            throw IOException("injected write failure for name filter")
        }
        if (failNextWrite) {
            failNextWrite = false
            val limit = shortWriteBytes
            shortWriteBytes = null
            if (limit != null) {
                file.parentFile?.mkdirs()
                val all = content.toByteArray(Charsets.UTF_8)
                val bytes = all.copyOf(limit.coerceIn(0, all.size))
                FileOutputStream(file).use { it.write(bytes) }
            }
            throw IOException("injected write failure")
        }
        delegate.writeUtf8Sync(file, content)
    }

    override fun atomicMove(from: File, to: File) {
        val nameFilter = failMoveTargetContains
        if (nameFilter != null && to.name.contains(nameFilter)) {
            failMoveTargetContains = null
            throw IOException("injected move failure for name filter")
        }
        if (failNextMove) {
            failNextMove = false
            throw IOException("injected move failure")
        }
        delegate.atomicMove(from, to)
    }

    override fun deleteIfExists(file: File): Boolean {
        val filter = failDeleteNameContains
        if (filter != null && file.name.contains(filter)) {
            return false
        }
        return delegate.deleteIfExists(file)
    }

    override fun listFiles(dir: File): Array<File>? = delegate.listFiles(dir)
}
