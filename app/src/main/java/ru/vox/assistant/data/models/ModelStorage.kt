package ru.vox.assistant.data.models

import android.content.Context
import android.os.StatFs
import java.io.File

/**
 * On-device model file layout: `filesDir/models/<modelId>/<fileName>`.
 */
interface ModelStorage {
    fun modelsRoot(): File
    fun modelDir(modelId: String): File
    fun targetFile(modelId: String, fileName: String): File
    fun partFile(modelId: String, fileName: String): File
    fun isDownloaded(modelId: String, fileName: String): Boolean
    fun deleteModel(modelId: String): Boolean
    fun freeBytes(): Long
    fun usedByVoxModelsBytes(): Long
}

class FileModelStorage(
    private val context: Context,
) : ModelStorage {

    override fun modelsRoot(): File =
        File(context.filesDir, MODELS_DIR).also { it.mkdirs() }

    override fun modelDir(modelId: String): File =
        File(modelsRoot(), modelId).also { it.mkdirs() }

    override fun targetFile(modelId: String, fileName: String): File =
        File(modelDir(modelId), fileName)

    override fun partFile(modelId: String, fileName: String): File =
        File(modelDir(modelId), "$fileName$PART_SUFFIX")

    override fun isDownloaded(modelId: String, fileName: String): Boolean {
        val file = targetFile(modelId, fileName)
        return file.isFile && file.length() > 0L
    }

    override fun deleteModel(modelId: String): Boolean {
        val dir = File(modelsRoot(), modelId)
        if (!dir.exists()) return true
        return dir.deleteRecursively()
    }

    override fun freeBytes(): Long {
        val path = context.filesDir.absolutePath
        return runCatching {
            val stat = StatFs(path)
            stat.availableBlocksLong * stat.blockSizeLong
        }.getOrDefault(0L)
    }

    override fun usedByVoxModelsBytes(): Long {
        val root = modelsRoot()
        if (!root.exists()) return 0L
        return root.walkTopDown()
            .filter { it.isFile && !it.name.endsWith(PART_SUFFIX) }
            .sumOf { it.length() }
    }

    companion object {
        const val MODELS_DIR = "models"
        const val PART_SUFFIX = ".part"
    }
}
