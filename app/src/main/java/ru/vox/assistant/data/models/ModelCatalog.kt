package ru.vox.assistant.data.models

/**
 * Built-in catalog of downloadable / selectable on-device models.
 */
object ModelCatalog {

    const val SYSTEM_STT_ID = "android-speech-recognizer"
    const val TINYASR_EN_RU_UK_ID = "tinyasr-en-ru-uk"
    const val GIGA_AM_ID = "gigaam-v3-ctc-int8"
    const val WHISPER_SMALL_ID = "whisper-small-int8"
    const val QWEN_1_5B_ID = "qwen2.5-1.5b-instruct-q4_k_m"
    const val QWEN_3B_ID = "qwen2.5-3b-instruct-q4_k_m"

    val entries: List<CatalogModel> = listOf(
        CatalogModel(
            id = SYSTEM_STT_ID,
            title = "Системный Android SpeechRecognizer",
            description = "Встроенное облачное/системное распознавание речи. Всегда доступно, скачивание не требуется.",
            group = ModelGroup.STT,
            source = ModelSource.Builtin,
            approximateBytes = 0L,
        ),
        CatalogModel(
            id = TINYASR_EN_RU_UK_ID,
            title = "TinyASR (на устройстве)",
            description = "Telegram TinyASR en-ru-uk. Распознавание на устройстве без сети.",
            group = ModelGroup.STT,
            source = ModelSource.Downloadable(
                defaultUrl = TinyAsrModelPack.ASR.url,
                fileName = TinyAsrModelPack.ASR.fileName,
                sha256 = TinyAsrModelPack.ASR.sha256,
                gzipPack = TinyAsrModelPack.files,
            ),
            approximateBytes = TinyAsrModelPack.files.sumOf { it.downloadBytes },
        ),
        CatalogModel(
            id = GIGA_AM_ID,
            title = "GigaAM v3 CTC (int8, русский)",
            description = "Файл модели для будущего sherpa-onnx (~225 МБ). " +
                "Можно скачать заранее, но нативный движок инференса ещё не встроен в APK.",
            group = ModelGroup.STT,
            source = ModelSource.Downloadable(
                defaultUrl = "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-ctc-giga-am-v3-russian-2025-12-16/resolve/main/model.int8.onnx",
                fileName = "model.int8.onnx",
                sha256 = null,
            ),
            approximateBytes = 225L * 1024L * 1024L,
        ),
        CatalogModel(
            id = WHISPER_SMALL_ID,
            title = "Whisper Small (int8, RU+EN)",
            description = "Файл Whisper Small (Q8, ~240 МБ) для будущего sherpa-onnx / whisper.cpp. " +
                "Скачивание сохраняет веса локально, но активация недоступна: " +
                "нативный движок ещё в разработке — голос работает через Android SpeechRecognizer.",
            group = ModelGroup.STT,
            source = ModelSource.Downloadable(
                defaultUrl = "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q8_0.bin",
                fileName = "ggml-small-q8_0.bin",
                sha256 = null,
            ),
            approximateBytes = 240L * 1024L * 1024L,
        ),
        CatalogModel(
            id = QWEN_1_5B_ID,
            title = "Qwen2.5-1.5B-Instruct (Q4_K_M)",
            description = "Файл GGUF (~1.1 ГБ) для будущего llama.cpp. " +
                "Можно скачать заранее; локальный LLM-инференс пока не встроен — отвечает облачный DeepSeek/API.",
            group = ModelGroup.LLM,
            source = ModelSource.Downloadable(
                defaultUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
                fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
                sha256 = null,
            ),
            approximateBytes = 1100L * 1024L * 1024L,
        ),
        CatalogModel(
            id = QWEN_3B_ID,
            title = "Qwen2.5-3B-Instruct (Q4_K_M)",
            description = "Файл GGUF (~2.1 ГБ) для будущего llama.cpp. " +
                "Можно скачать заранее; локальный LLM-инференс пока не встроен — отвечает облачный DeepSeek/API.",
            group = ModelGroup.LLM,
            source = ModelSource.Downloadable(
                defaultUrl = "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf",
                fileName = "qwen2.5-3b-instruct-q4_k_m.gguf",
                sha256 = null,
            ),
            approximateBytes = 2100L * 1024L * 1024L,
        ),
    )

    fun find(id: String): CatalogModel? = entries.firstOrNull { it.id == id }

    fun sttModels(): List<CatalogModel> = entries.filter { it.group == ModelGroup.STT }

    fun llmModels(): List<CatalogModel> = entries.filter { it.group == ModelGroup.LLM }
}

enum class ModelGroup {
    STT,
    LLM,
}

data class CatalogModel(
    val id: String,
    val title: String,
    val description: String,
    val group: ModelGroup,
    val source: ModelSource,
    val approximateBytes: Long,
)

sealed class ModelSource {
    data object Builtin : ModelSource()

    data class Downloadable(
        val defaultUrl: String,
        val fileName: String,
        val sha256: String? = null,
        /** When set, the model is this fixed set of verified gzip files, installed together. */
        val gzipPack: List<GzipModelFile> = emptyList(),
    ) : ModelSource() {
        fun isDownloaded(modelId: String, storage: ModelStorage): Boolean =
            if (gzipPack.isEmpty()) {
                storage.isDownloaded(modelId, fileName)
            } else {
                gzipPack.all { storage.targetFile(modelId, it.fileName).length() == it.unpackedBytes }
            }
    }
}

/** One gzip-compressed model file with exact sizes; [sha256] covers the compressed download. */
data class GzipModelFile(
    val url: String,
    val fileName: String,
    val downloadBytes: Long,
    val sha256: String,
    val unpackedBytes: Long,
)
