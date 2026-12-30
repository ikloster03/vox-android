package ru.vox.assistant.data.models

import java.io.File
import java.io.RandomAccessFile
import ru.vox.core.audio.tinyasr.TinyAsrBackend

class TestTinyAsrBackend : TinyAsrBackend {
    var available = true
    var loadError: Exception? = null
    var pushOutput: String? = "[]"
    var liveModels = 0
    var liveSessions = 0
    var pushedSamples = 0

    override fun isAvailable() = available
    override val unavailableReason: String?
        get() = if (available) null else "UnsatisfiedLinkError: libvox_tinyasr.so not found"

    override fun load(asrPath: String, vadPath: String, threads: Int): Long {
        loadError?.let { throw it }
        liveModels++
        return 1L
    }

    override fun free(models: Long) { liveModels-- }
    override fun newSession(models: Long, language: String, beam: Int): Long {
        liveSessions++
        return 2L
    }

    override fun push(session: Long, pcm: FloatArray, count: Int): String? {
        pushedSamples += count
        return pushOutput
    }

    override fun finish(session: Long): String = "[]"
    override fun freeSession(session: Long) { liveSessions-- }
}

/** Sparse files with the exact installed sizes, so the real pack check accepts them. */
fun ModelStorage.writeTinyAsrPack() {
    for (file in TinyAsrModelPack.files) {
        RandomAccessFile(targetFile(TinyAsrModelPack.MODEL_ID, file.fileName), "rw")
            .use { it.setLength(file.unpackedBytes) }
    }
}

class TestModelPrefs(initial: String = ModelCatalog.SYSTEM_STT_ID) : ModelPrefs {
    override var wifiOnly: Boolean = true
    override var activeSttModelId: String = initial
    override var activeLlmModelId: String? = null
    override var preferredRecognitionService: String = ""
    override fun customUrl(modelId: String): String? = null
    override fun setCustomUrl(modelId: String, url: String?) = Unit
    override fun resolveUrl(model: CatalogModel): String? =
        (model.source as? ModelSource.Downloadable)?.defaultUrl
}

class TestModelStorage(private val root: File) : ModelStorage {
    override fun modelsRoot(): File = File(root, "models").also { it.mkdirs() }
    override fun modelDir(modelId: String): File = File(modelsRoot(), modelId).also { it.mkdirs() }
    override fun targetFile(modelId: String, fileName: String): File = File(modelDir(modelId), fileName)
    override fun partFile(modelId: String, fileName: String): File =
        File(modelDir(modelId), "$fileName${FileModelStorage.PART_SUFFIX}")
    override fun isDownloaded(modelId: String, fileName: String): Boolean =
        targetFile(modelId, fileName).let { it.isFile && it.length() > 0L }
    override fun deleteModel(modelId: String): Boolean =
        File(modelsRoot(), modelId).deleteRecursively()
    override fun freeBytes(): Long = 1L shl 30
    override fun usedByVoxModelsBytes(): Long = 0L
}
