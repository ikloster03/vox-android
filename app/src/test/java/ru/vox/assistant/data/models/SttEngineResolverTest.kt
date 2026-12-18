package ru.vox.assistant.data.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SttEngineResolverTest {

    @Test
    fun onDeviceRuntimeNotReady_onlySystemSttSelectable() {
        assertFalse(SttEngineResolver.isOnDeviceSttRuntimeReady())
        assertTrue(SttEngineResolver.isSelectableAsActiveStt(ModelCatalog.SYSTEM_STT_ID))
        assertFalse(SttEngineResolver.isSelectableAsActiveStt(ModelCatalog.WHISPER_SMALL_ID))
        assertFalse(SttEngineResolver.isSelectableAsActiveStt(ModelCatalog.GIGA_AM_ID))
    }

    @Test
    fun resolveActiveStt_fallsBackFromWhisperToAndroid() {
        val prefs = object : ModelPrefs {
            override var wifiOnly: Boolean = true
            override var activeSttModelId: String = ModelCatalog.WHISPER_SMALL_ID
            override var activeLlmModelId: String? = null
            override var preferredRecognitionService: String = ""
            override fun customUrl(modelId: String): String? = null
            override fun setCustomUrl(modelId: String, url: String?) = Unit
            override fun resolveUrl(model: CatalogModel): String? = null
        }

        val effective = SttEngineResolver.resolveActiveSttModelId(prefs)
        assertEquals(ModelCatalog.SYSTEM_STT_ID, effective)
        assertEquals(ModelCatalog.SYSTEM_STT_ID, prefs.activeSttModelId)
    }

    @Test
    fun resolveActiveStt_keepsSystemSelection() {
        val prefs = object : ModelPrefs {
            override var wifiOnly: Boolean = true
            override var activeSttModelId: String = ModelCatalog.SYSTEM_STT_ID
            override var activeLlmModelId: String? = null
            override var preferredRecognitionService: String = ""
            override fun customUrl(modelId: String): String? = null
            override fun setCustomUrl(modelId: String, url: String?) = Unit
            override fun resolveUrl(model: CatalogModel): String? = null
        }
        assertEquals(
            ModelCatalog.SYSTEM_STT_ID,
            SttEngineResolver.resolveActiveSttModelId(prefs),
        )
    }
}
