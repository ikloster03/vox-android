package ru.vox.assistant

import android.app.Application
import ru.vox.assistant.data.SecureSettingsStore

class VoxApp : Application() {
    lateinit var settingsStore: SecureSettingsStore
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        settingsStore = SecureSettingsStore(this)
    }

    companion object {
        @Volatile
        lateinit var instance: VoxApp
            private set
    }
}
