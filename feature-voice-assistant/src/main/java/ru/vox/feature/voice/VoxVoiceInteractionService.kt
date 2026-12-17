package ru.vox.feature.voice

import android.service.voice.VoiceInteractionService

/**
 * System Digital Assistant entry point.
 * Long-press Power / Home / Bluetooth headset can launch this service
 * when Vox is set as the default digital assistant.
 */
class VoxVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
    }

    override fun onShutdown() {
        super.onShutdown()
    }
}
