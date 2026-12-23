package ru.vox.assistant.data.ondevice

/**
 * Recommended MediaPipe-compatible on-device LLM models (.task / .bin).
 */
object OnDeviceModelCatalog {

    const val GEMMA3_1B_ID = "gemma3-1b-it-int4"
    const val GEMMA3_270M_ID = "gemma3-270m-it-q8"
    const val GEMMA2_2B_ID = "gemma2-2b-it-int8"

    val entries: List<OnDeviceCatalogModel> = listOf(
        OnDeviceCatalogModel(
            id = GEMMA3_1B_ID,
            title = "Gemma 3 1B IT (int4)",
            descriptionEn = "Compact MediaPipe .task (~529 MB). EN primary, basic RU. CPU/GPU.",
            descriptionRu = "Компактная MediaPipe .task (~529 МБ). EN, базовый RU. CPU/GPU.",
            fileName = "gemma3-1b-it-int4.task",
            downloadUrl =
                "https://huggingface.co/litert-community/Gemma3-1B-IT/resolve/main/gemma3-1b-it-int4.task",
            approximateBytes = 529L * 1024L * 1024L,
            languages = listOf("en", "ru"),
            needsHuggingFaceToken = true,
        ),
        OnDeviceCatalogModel(
            id = GEMMA3_270M_ID,
            title = "Gemma 3 270M IT (q8)",
            descriptionEn = "Smallest MediaPipe .task (~300 MB). Fast on mid-range phones. EN/limited RU.",
            descriptionRu = "Самая лёгкая MediaPipe .task (~300 МБ). Быстрая на средних телефонах. EN/ограниченный RU.",
            fileName = "gemma3-270m-it-q8.task",
            downloadUrl =
                "https://huggingface.co/litert-community/gemma-3-270m-it/resolve/main/gemma3-270m-it-q8.task",
            approximateBytes = 300L * 1024L * 1024L,
            languages = listOf("en", "ru"),
            needsHuggingFaceToken = true,
        ),
        OnDeviceCatalogModel(
            id = GEMMA2_2B_ID,
            title = "Gemma 2 2B IT (int8)",
            descriptionEn = "Stronger MediaPipe .task (~1.5 GB). Better tool following. EN/RU prompts.",
            descriptionRu = "Более сильная MediaPipe .task (~1.5 ГБ). Лучше следует tool-инструкциям. EN/RU.",
            fileName = "gemma2_q8_multi-prefill-seq_ekv1280.task",
            downloadUrl =
                "https://huggingface.co/litert-community/Gemma2-2B-IT/resolve/main/gemma2_q8_multi-prefill-seq_ekv1280.task",
            approximateBytes = 1500L * 1024L * 1024L,
            languages = listOf("en", "ru"),
            needsHuggingFaceToken = true,
        ),
    )

    fun find(id: String): OnDeviceCatalogModel? = entries.firstOrNull { it.id == id }

    fun isCompatibleExtension(fileName: String): Boolean {
        val lower = fileName.lowercase()
        return lower.endsWith(".task") || lower.endsWith(".bin")
    }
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
)
