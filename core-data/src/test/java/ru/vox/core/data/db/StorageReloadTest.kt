package ru.vox.core.data.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.vox.core.data.storage.StorageLoadState
import ru.vox.core.data.tasks.SqliteVoxTasksStore

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class StorageReloadTest {
    @Test
    fun failedSecondQueryKeepsBothSnapshotsUntilRetry() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "reload-${System.nanoTime()}.db"
        val helper = VoxLocalDbHelper(context, name)
        try {
            val store = SqliteVoxTasksStore(helper)
            val project = store.createProject("Before")
            val task = store.createTask("Keep", projectId = project.id)
            val db = helper.writableDatabase
            db.execSQL("UPDATE task_projects SET name = 'After'")
            db.execSQL("ALTER TABLE tasks RENAME TO unavailable")
            store.load()
            assertTrue(store.loadState.value is StorageLoadState.Failed)
            assertEquals("Before", store.projects.value.single().name)
            assertEquals(task.id, store.tasks.value.single().id)
            db.execSQL("ALTER TABLE unavailable RENAME TO tasks")
            store.load()
            assertEquals(StorageLoadState.Ready, store.loadState.value)
            assertEquals("After", store.projects.value.single().name)
            assertEquals(task.id, store.tasks.value.single().id)
        } finally {
            helper.close()
            context.deleteDatabase(name)
        }
    }
}
