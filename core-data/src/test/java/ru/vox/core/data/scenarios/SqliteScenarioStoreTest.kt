package ru.vox.core.data.scenarios

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.vox.core.data.db.VoxLocalDbHelper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class SqliteScenarioStoreTest {

    private fun store(): SqliteScenarioStore {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "scenarios_${System.nanoTime()}.db"
        context.deleteDatabase(name)
        return SqliteScenarioStore(VoxLocalDbHelper(context, name = name, version = 4))
            .also { runBlocking { it.load() } }
    }

    @Test
    fun enableFlags_persist() = runBlocking {
        runBlocking {
            val s = store()
            assertTrue(s.isEnabled("clocks.alarm.create", defaultEnabled = true))
            s.setEnabled("clocks.alarm.create", false)
            assertFalse(s.isEnabled("clocks.alarm.create", defaultEnabled = true))
        }
    }

    @Test
    fun enableFlags_surviveReopen() = runBlocking {
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val name = "scenarios_reopen_${System.nanoTime()}.db"
            val first = VoxLocalDbHelper(context, name = name)
            val firstStore = SqliteScenarioStore(first).also { runBlocking { it.load() } }
            firstStore.setEnabled("clocks.timer.start", false)
            first.close()
            val second = VoxLocalDbHelper(context, name = name)
            val secondStore = SqliteScenarioStore(second).also { runBlocking { it.load() } }
            assertFalse(secondStore.isEnabled("clocks.timer.start"))
            second.close()
        }
    }

    @Test
    fun customCrud() = runBlocking {
        runBlocking {
            val s = store()
            val row = s.createCustom(
                categoryId = "clocks",
                title = "Мой",
                prompt = "Открой часы",
            )
            assertEquals("Мой", s.getCustom(row.id)?.title)
            s.updateCustom(row.id, title = "Новый", prompt = "Другой")
            assertEquals("Новый", s.getCustom(row.id)?.title)
            assertTrue(s.deleteCustom(row.id))
            assertNull(s.getCustom(row.id))
        }
    }
}
