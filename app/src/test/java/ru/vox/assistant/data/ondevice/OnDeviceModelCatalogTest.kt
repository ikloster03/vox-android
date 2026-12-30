package ru.vox.assistant.data.ondevice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnDeviceModelCatalogTest {

    @Test
    fun recommendedCatalog_isPublicNonGatedWithAccurateSizes() {
        assertEquals(3, OnDeviceModelCatalog.entries.size)
        OnDeviceModelCatalog.entries.forEach { model ->
            assertFalse(
                "recommended model ${model.id} must not require HF token",
                model.needsHuggingFaceToken,
            )
            assertTrue(
                "recommended model ${model.id} must use litert-community URL",
                model.downloadUrl.startsWith("https://huggingface.co/litert-community/"),
            )
            assertFalse(
                "recommended model ${model.id} must not point at gated Gemma repos",
                model.downloadUrl.contains("Gemma", ignoreCase = true),
            )
            assertTrue(model.approximateBytes > 0L)
            assertTrue(model.descriptionEn.isNotBlank())
            assertTrue(model.descriptionRu.isNotBlank())
            assertTrue(OnDeviceModelCatalog.isCompatibleExtension(model.fileName))
            assertTrue(model.maxContextTokens in 64..4096)
        }

        val qwen15 = OnDeviceModelCatalog.find(OnDeviceModelCatalog.QWEN25_1_5B_ID)!!
        assertEquals(1_598_556_720L, qwen15.approximateBytes)
        assertEquals(4096, qwen15.maxContextTokens)

        val qwen05 = OnDeviceModelCatalog.find(OnDeviceModelCatalog.QWEN25_0_5B_ID)!!
        assertEquals(546_660_344L, qwen05.approximateBytes)
        assertEquals(1280, qwen05.maxContextTokens)

        val phi = OnDeviceModelCatalog.find(OnDeviceModelCatalog.PHI4_MINI_ID)!!
        assertEquals(3_910_050_199L, phi.approximateBytes)
        assertEquals(4096, phi.maxContextTokens)
    }

    @Test
    fun resolveMaxContextTokens_prefersCatalogThenEkvFilename() {
        assertEquals(
            1280,
            OnDeviceModelCatalog.resolveMaxContextTokens(
                modelId = OnDeviceModelCatalog.QWEN25_0_5B_ID,
            ),
        )
        assertEquals(
            1280,
            OnDeviceModelCatalog.resolveMaxContextTokens(
                fileName = "Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task",
            ),
        )
        assertEquals(
            4096,
            OnDeviceModelCatalog.resolveMaxContextTokens(
                path = "/data/llm_models/x/Phi-4-mini-instruct_multi-prefill-seq_q8_ekv4096.task",
            ),
        )
        assertEquals(
            OnDeviceModelCatalog.DEFAULT_MAX_CONTEXT_TOKENS,
            OnDeviceModelCatalog.resolveMaxContextTokens(fileName = "custom.task"),
        )
    }
}
