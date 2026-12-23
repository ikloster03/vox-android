package ru.vox.assistant.data.ondevice

/**
 * Recommended MediaPipe-compatible on-device LLM models (.task / .bin).
 * Default entries use public (non-gated) litert-community URLs so anonymous
 * downloads work without a Hugging Face token.
 */
object OnDeviceModelCatalog {

    const val QWEN25_1_5B_ID = "qwen25-1.5b-instruct-q8"
    const val QWEN25_0_5B_ID = "qwen25-0.5b-instruct-q8"
    const val PHI4_MINI_ID = "phi4-mini-instruct-q8"

    /** Conservative default when the model does not advertise an ekv / catalog limit. */
    const val DEFAULT_MAX_CONTEXT_TOKENS = 4096

    val entries: List<OnDeviceCatalogModel> = listOf(
        OnDeviceCatalogModel(
            id = QWEN25_1_5B_ID,
            title = "Qwen 2.5 1.5B Instruct (q8)",
            descriptionEn =
                "Recommended balance of RU/EN & tool-calling (~1.5 GB, 4K context). Public MediaPipe .task.",
            descriptionRu =
                "Рекомендуемый баланс RU/EN и tool-calling (~1.5 ГБ, контекст 4K). Публичная MediaPipe .task.",
            fileName = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.task",
            downloadUrl =
                "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/main/" +
                    "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.task",
            approximateBytes = 1_598_556_720L,
            languages = listOf("en", "ru"),
            needsHuggingFaceToken = false,
            maxContextTokens = 4096,
        ),
        OnDeviceCatalogModel(
            id = QWEN25_0_5B_ID,
            title = "Qwen 2.5 0.5B Instruct (q8)",
            descriptionEn =
                "Compact & fast (~521 MB, 1280 context). Stronger RU than Gemma. Public MediaPipe .task.",
            descriptionRu =
                "Компактная и быстрая (~521 МБ, контекст 1280). RU лучше Gemma. Публичная MediaPipe .task.",
            fileName = "Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            downloadUrl =
                "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/resolve/main/" +
                    "Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            approximateBytes = 546_660_344L,
            languages = listOf("en", "ru"),
            needsHuggingFaceToken = false,
            maxContextTokens = 1280,
        ),
        OnDeviceCatalogModel(
            id = PHI4_MINI_ID,
            title = "Phi-4 Mini Instruct (q8)",
            descriptionEn =
                "Stronger 3.8B model for flagship phones (~3.6 GB, 4K context). Public MediaPipe .task.",
            descriptionRu =
                "Более сильная модель 3.8B для флагманов (~3.6 ГБ, контекст 4K). Публичная MediaPipe .task.",
            fileName = "Phi-4-mini-instruct_multi-prefill-seq_q8_ekv4096.task",
            downloadUrl =
                "https://huggingface.co/litert-community/Phi-4-mini-instruct/resolve/main/" +
                    "Phi-4-mini-instruct_multi-prefill-seq_q8_ekv4096.task",
            approximateBytes = 3_910_050_199L,
            languages = listOf("en", "ru"),
            needsHuggingFaceToken = false,
            maxContextTokens = 4096,
        ),
    )

    fun find(id: String): OnDeviceCatalogModel? = entries.firstOrNull { it.id == id }

    fun isCompatibleExtension(fileName: String): Boolean {
        val lower = fileName.lowercase()
        return lower.endsWith(".task") || lower.endsWith(".bin")
    }

    /**
     * Resolves the MediaPipe context / KV-cache limit for a model id, file name, or path.
     * Prefers catalog metadata, then `ekvNNNN` in the file name.
     */
    fun resolveMaxContextTokens(
        modelId: String? = null,
        fileName: String? = null,
        path: String? = null,
    ): Int {
        modelId?.let { id ->
            find(id)?.maxContextTokens?.let { return it.coerceIn(64, DEFAULT_MAX_CONTEXT_TOKENS) }
        }
        val name = fileName
            ?: path?.substringAfterLast('/')
            ?: return DEFAULT_MAX_CONTEXT_TOKENS
        return parseEkvContextTokens(name) ?: DEFAULT_MAX_CONTEXT_TOKENS
    }

    fun parseEkvContextTokens(fileName: String): Int? {
        val match = EKV_REGEX.find(fileName) ?: return null
        return match.groupValues[1].toIntOrNull()
            ?.coerceIn(64, DEFAULT_MAX_CONTEXT_TOKENS)
    }

    private val EKV_REGEX = Regex("""ekv(\d+)""", RegexOption.IGNORE_CASE)
}

data class OnDeviceCatalogModel(
    val id: String,
    val title: String,
    val descriptionEn: String,
    val descriptionRu: String,
    val fileName: String,
    val downloadUrl: String,
    val approximateBytes: Long,
    val languages: List<String>,
    val needsHuggingFaceToken: Boolean = false,
    val maxContextTokens: Int = OnDeviceModelCatalog.DEFAULT_MAX_CONTEXT_TOKENS,
)
