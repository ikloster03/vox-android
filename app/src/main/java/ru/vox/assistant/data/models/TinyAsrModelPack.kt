package ru.vox.assistant.data.models

import ru.vox.core.audio.tinyasr.TinyAsrModelFiles

/** The TinyASR `en-ru-uk` recognizer and its Silero VAD, downloaded on demand. Never in the APK. */
object TinyAsrModelPack {

    const val MODEL_ID = ModelCatalog.TINYASR_EN_RU_UK_ID
    const val MODEL_NAME = "en-ru-uk"

    /**
     * Pinned Hugging Face revision matching the checksums below and the pinned native library.
     * Bump it together with `native/tinyasr/PINNED_COMMIT`.
     */
    const val HF_REVISION = "fd84d0d9d53869464859e521b7e783ddae89f056"
    private const val BASE_URL =
        "https://huggingface.co/TelegramMessenger/TinyASR/resolve/$HF_REVISION/models"

    val ASR = GzipModelFile(
        url = "$BASE_URL/en-ru-uk.tzf.gz",
        fileName = "en-ru-uk.tzf",
        downloadBytes = 33_400_935L,
        sha256 = "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53",
        unpackedBytes = 38_257_705L,
    )

    val VAD = GzipModelFile(
        url = "$BASE_URL/silero_vad.onnx.gz",
        fileName = "silero_vad.onnx",
        downloadBytes = 1_936_861L,
        sha256 = "4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13",
        unpackedBytes = 2_204_103L,
    )

    val files: List<GzipModelFile> = listOf(ASR, VAD)

    fun modelFiles(storage: ModelStorage): TinyAsrModelFiles = TinyAsrModelFiles(
        asr = storage.targetFile(MODEL_ID, ASR.fileName),
        vad = storage.targetFile(MODEL_ID, VAD.fileName),
    )

    fun isDownloaded(storage: ModelStorage): Boolean =
        files.all { storage.targetFile(MODEL_ID, it.fileName).length() == it.unpackedBytes }

    fun bytesOnDisk(storage: ModelStorage): Long =
        files.sumOf { storage.targetFile(MODEL_ID, it.fileName).length() }

    /** All STT models stored on the device, including inactive catalog entries. */
    fun downloadedSttCount(storage: ModelStorage): Int = ModelCatalog.sttModels().count { model ->
        val source = model.source as? ModelSource.Downloadable ?: return@count false
        source.isDownloaded(model.id, storage)
    }
}
