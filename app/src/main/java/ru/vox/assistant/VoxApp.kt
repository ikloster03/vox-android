package ru.vox.assistant

import android.app.Application
import ru.vox.assistant.data.ChatMemoryStore
import ru.vox.assistant.data.SecureSettingsStore
import ru.vox.assistant.data.models.ConnectivityNetworkGuard
import ru.vox.assistant.data.models.FileModelStorage
import ru.vox.assistant.data.models.ModelDownloadManager
import ru.vox.assistant.data.models.ModelPreferences
import ru.vox.assistant.data.models.ModelStorage
import ru.vox.assistant.data.models.NetworkGuard
import ru.vox.assistant.ui.assistant.AssistRuntime
import ru.vox.assistant.ui.assistant.DefaultAssistRuntimeHost

class VoxApp : Application() {
    lateinit var settingsStore: SecureSettingsStore
        private set
    lateinit var modelPreferences: ModelPreferences
        private set
    lateinit var modelStorage: ModelStorage
        private set
    lateinit var networkGuard: NetworkGuard
        private set
    lateinit var modelDownloadManager: ModelDownloadManager
        private set
    lateinit var chatMemoryStore: ChatMemoryStore
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        settingsStore = SecureSettingsStore(this)
        modelPreferences = ModelPreferences(this)
        modelStorage = FileModelStorage(this)
        networkGuard = ConnectivityNetworkGuard(this)
        chatMemoryStore = ChatMemoryStore(this)
        modelDownloadManager = ModelDownloadManager(
            storage = modelStorage,
            preferences = modelPreferences,
            networkGuard = networkGuard,
        )
        modelDownloadManager.refreshStates()
        AssistRuntime.host = DefaultAssistRuntimeHost(this)
    }

    companion object {
        @Volatile
        lateinit var instance: VoxApp
            private set
    }
}
