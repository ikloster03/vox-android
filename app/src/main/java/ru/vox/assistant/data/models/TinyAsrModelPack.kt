package ru.vox.assistant.data.models

import java.io.File

/**
 * On-disk layout and integrity constants for the TinyASR `en-ru-uk` pack.
 * ASR weights are never bundled in the APK — only downloaded here.
 */
object TinyAsrModelPack {

    const val MODEL_ID = ModelCatalog.TINYASR_EN_RU_UK_ID
    const val ASR_FILE = "en-ru-uk.tzf"
    const val VAD_FILE = "silero_vad.onnx"
    const val ASR_GZ = "en-ru-uk.tzf.gz"
    const val VAD_GZ = "silero_vad.onnx.gz"

    /** Hugging Face LFS SHA-256 of `models/en-ru-uk.tzf.gz`. */
    const val ASR_GZ_SHA256 = "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53"
    const val ASR_GZ_BYTES = 33_400_935L

    /** Hugging Face LFS SHA-256 of `models/silero_vad.onnx.gz`. */
    const val VAD_GZ_SHA256 = "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13"
    const val VAD_GZ_BYTES = 1_936_861L

    const val ASR_URL =
        "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/en-ru-uk.tzf.gz"
    const val VAD_URL =
        "https://huggingface.co/TelegramMessenger/TinyASR/resolve/main/models/silero_vad.onnx.gz"

    fun asrFile(storage: ModelStorage): File = storage.targetFile(MODEL_ID, ASR_FILE)

    fun vadFile(storage: ModelStorage): File = storage.targetFile(MODEL_ID, VAD_FILE)

    fun isDownloaded(storage: ModelStorage): Boolean =
        storage.isDownloaded(MODEL_ID, ASR_FILE) && storage.isDownloaded(MODEL_ID, VAD_FILE)

    fun downloadedSttPackCount(storage: ModelStorage): Int {
        var count = 0
        if (isDownloaded(storage)) count++
        // Legacy Whisper/GigaAM file downloads still count toward diagnostics.
        for (model in ModelCatalog.sttModels()) {
            val source = model.source as? ModelSource.Downloadable ?: continue
            if (model.id == MODEL_ID) continue
            if (storage.isDownloaded(model.id, source.fileName)) count++
        }
        return count
    }
}
