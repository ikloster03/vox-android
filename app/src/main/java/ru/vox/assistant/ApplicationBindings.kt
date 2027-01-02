package ru.vox.assistant

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Singleton
import ru.vox.assistant.data.ActionMemoryStore
import ru.vox.assistant.data.ChatMemoryStore
import ru.vox.assistant.data.PlanRepository
import ru.vox.assistant.data.models.ConnectivityNetworkGuard
import ru.vox.assistant.data.models.NetworkGuard
import ru.vox.core.audio.AndroidSpeechRecognizerSttEngine
import ru.vox.core.audio.SttEngine
import ru.vox.core.data.db.VoxLocalDbHelper
import ru.vox.core.data.notes.SqliteVoxNotesStore
import ru.vox.core.data.notes.VoxNotesStore
import ru.vox.core.data.scenarios.SqliteScenarioStore
import ru.vox.core.data.storage.StorageDispatchers
import ru.vox.core.data.tasks.SqliteVoxTasksStore
import ru.vox.core.data.tasks.VoxTasksStore

fun interface SpeechFactory {
    fun create(service: String?, language: String): SttEngine
}

@Module
@InstallIn(SingletonComponent::class)
object DeviceBindings {
    @Provides
    @Singleton
    fun network(@ApplicationContext context: Context): NetworkGuard =
        ConnectivityNetworkGuard(context)

    @Provides
    @Singleton
    fun speech(@ApplicationContext context: Context) = SpeechFactory { service, language ->
        AndroidSpeechRecognizerSttEngine(
            context = context,
            preferredRecognitionService = service,
            language = language,
        )
    }
}

@Module
@InstallIn(SingletonComponent::class)
object StorageBindings {
    @Provides
    @Singleton
    fun dispatchers() = StorageDispatchers(warnOnMainThread = BuildConfig.DEBUG)

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context) = VoxLocalDbHelper(context)

    @Provides
    @Singleton
    fun tasks(db: VoxLocalDbHelper, io: StorageDispatchers): VoxTasksStore =
        SqliteVoxTasksStore(db, io)

    @Provides
    @Singleton
    fun notes(db: VoxLocalDbHelper, io: StorageDispatchers): VoxNotesStore =
        SqliteVoxNotesStore(db, io)

    @Provides
    @Singleton
    fun scenarios(db: VoxLocalDbHelper, io: StorageDispatchers) = SqliteScenarioStore(db, io)
}

@Singleton
class ApplicationBindings @Inject constructor(
    val dispatchers: StorageDispatchers,
    val plan: PlanRepository,
    val chat: ChatMemoryStore,
    val actions: ActionMemoryStore,
    val stores: DatabaseStores,
    val network: NetworkGuard,
    val speech: SpeechFactory,
)

@Singleton
class DatabaseStores @Inject constructor(
    val tasks: VoxTasksStore,
    val notes: VoxNotesStore,
    val scenarios: SqliteScenarioStore,
)
