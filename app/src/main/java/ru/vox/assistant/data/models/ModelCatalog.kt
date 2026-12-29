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
            title = "Системный (Google)",
            description = "Android SpeechRecognizer / Google Speech Services. Всегда доступно, скачивание не требуется.",
            group = ModelGroup.STT,
            source = ModelSource.Builtin,
            approximateBytes = 0L,
        ),
        CatalogModel(
            id = TINYASR_EN_RU_UK_ID,
            title = "TinyASR (на устройстве)",
            description = "Telegram TinyASR EN/RU/UK (~32 МиБ + VAD). Скачивается по запросу; работает офлайн через libvox_tinyasr.",
            group = ModelGroup.STT,
            source = ModelSource.Downloadable(
                defaultUrl = TinyAsrModelPack.ASR_URL,
                fileName = TinyAsrModelPack.ASR_FILE,
                sha256 = TinyAsrModelPack.ASR_GZ_SHA256,
                downloadFileName = TinyAsrModelPack.ASR_GZ,
                expectedDownloadBytes = TinyAsrModelPack.ASR_GZ_BYTES,
                decompressGzip = true,
                companions = listOf(
                    ModelCompanionDownload(
                        url = TinyAsrModelPack.VAD_URL,
                        fileName = TinyAsrModelPack.VAD_FILE,
                        downloadFileName = TinyAsrModelPack.VAD_GZ,
                        sha256 = TinyAsrModelPack.VAD_GZ_SHA256,
                        expectedDownloadBytes = TinyAsrModelPack.VAD_GZ_BYTES,
                        decompressGzip = true,
                    ),
                ),
            ),
            approximateBytes = TinyAsrModelPack.ASR_GZ_BYTES + TinyAsrModelPack.VAD_GZ_BYTES,
        ),
        CatalogModel(
            id = GIGA_AM_ID,
            title = "GigaAM v3 CTC (int8, русский)",
            description = "Файл модели для будущего sherpa-onnx (~225 МБ). " +
                "Можно скачать заранее; активный STT — Android SpeechRecognizer или TinyASR.",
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
                "Скачивание сохраняет веса локально; активация как STT недоступна.",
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
        /** Final on-disk file name after optional gunzip. */
        val fileName: String,
        val sha256: String? = null,
        /** Remote / temporary name when different from [fileName] (e.g. `.gz`). */
        val downloadFileName: String? = null,
        val expectedDownloadBytes: Long? = null,
        val decompressGzip: Boolean = false,
        val companions: List<ModelCompanionDownload> = emptyList(),
    ) : ModelSource() {
        fun remoteFileName(): String = downloadFileName ?: fileName
    }
}

data class ModelCompanionDownload(
    val url: String,
    val fileName: String,
    val downloadFileName: String? = null,
    val sha256: String? = null,
    val expectedDownloadBytes: Long? = null,
    val decompressGzip: Boolean = false,
) {
    fun remoteFileName(): String = downloadFileName ?: fileName
}
