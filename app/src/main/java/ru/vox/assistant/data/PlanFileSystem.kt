package ru.vox.assistant.data

import java.io.File
import java.io.FileOutputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Small filesystem seam for Plan durability.
 * Unit tests inject short writes / rename failures without a framework.
 */
interface PlanFileSystem {
    fun exists(file: File): Boolean
    fun readUtf8(file: File): String
    /** Creates parents, writes all bytes, then fsyncs before closing. */
    fun writeUtf8Sync(file: File, content: String)
    /** Atomically replaces [to] with [from] when the platform allows. */
    fun atomicMove(from: File, to: File)
    fun deleteIfExists(file: File): Boolean
    fun listFiles(dir: File): Array<File>?
}

object RealPlanFileSystem : PlanFileSystem {
    override fun exists(file: File): Boolean = file.exists()

    override fun readUtf8(file: File): String = file.readText(Charsets.UTF_8)

    override fun writeUtf8Sync(file: File, content: String) {
        file.parentFile?.mkdirs()
        val bytes = content.toByteArray(Charsets.UTF_8)
        FileOutputStream(file).use { fos ->
            fos.write(bytes)
            fos.fd.sync()
        }
    }

    override fun atomicMove(from: File, to: File) {
        to.parentFile?.mkdirs()
        try {
            Files.move(
                from.toPath(),
                to.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                from.toPath(),
                to.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
    }

    override fun deleteIfExists(file: File): Boolean =
        !file.exists() || file.delete()

    override fun listFiles(dir: File): Array<File>? = dir.listFiles()
}
