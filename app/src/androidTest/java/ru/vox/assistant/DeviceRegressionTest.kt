package ru.vox.assistant

import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ru.vox.core.data.db.VoxLocalDbHelper
import ru.vox.core.data.notes.SqliteVoxNotesStore
import ru.vox.core.data.storage.StorageLoadState
import ru.vox.feature.a11y.AssistantServiceLifecycle

/** Runs against a freshly installed APK. Never grants accessibility or performs external actions. */
@RunWith(AndroidJUnit4::class)
class DeviceRegressionTest {
    private val app get() = ApplicationProvider.getApplicationContext<VoxApp>()

    @Test
    fun cleanInstall() = runBlocking {
        val notes = app.voxNotesStore
        val loaded = withTimeout(30_000L) {
            notes.loadState.first { it != StorageLoadState.Loading }
        }
        assertEquals(StorageLoadState.Ready, loaded)
        assertTrue(notes.notes.value.isEmpty())
        assertTrue(notes.notebooks.value.isEmpty())
        assertTrue(app.hasAgentSession())
    }

    @Test
    fun databaseReopen() = runBlocking {
        val name = "reopen-${UUID.randomUUID()}.db"
        try {
            val notebook = VoxLocalDbHelper(app, name).use { helper ->
                val store = SqliteVoxNotesStore(helper)
                assertTrue(store.listNotebooks().isEmpty())
                store.createNotebook("Избранное")
            }
            VoxLocalDbHelper(app, name).use { helper ->
                val reopened = SqliteVoxNotesStore(helper)
                reopened.load()
                assertEquals(StorageLoadState.Ready, reopened.loadState.value)
                assertEquals(notebook, reopened.notebooks.value.single())
                assertEquals(notebook, reopened.getNotebook(notebook.id))
            }
        } finally {
            app.deleteDatabase(name)
        }
    }

    @Test
    fun activityRecreation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var previous: MainActivity
            val store = app.planRepository
            val session = app.runtime
            scenario.onActivity { previous = it }
            scenario.recreate()
            scenario.onActivity { current ->
                assertNotSame(previous, current)
                assertSame(app, current.application)
                assertSame(store, app.planRepository)
                assertSame(session, app.runtime)
                assertFalse(session.resources.closed)
            }
        }
    }

    @Test
    fun serviceTeardown() {
        // Exercise the same binding and disconnect callback as VoxAccessibilityService.
        // Substitute a recording action for a real tap, including one late callback.
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val lifecycle: AssistantServiceLifecycle = app
            val disconnect = lifecycle.bindAssistant()
            val old = app.runtime.resources
            val actions = mutableListOf<String>()
            val perform = old.guard<String> { actions.add(it) }
            old.attach { actions.add("released") }
            perform("tap")
            disconnect()
            val replacement = app.runtime.resources
            perform("late tap")
            disconnect()
            assertTrue(old.closed)
            assertNotSame(old, replacement)
            assertSame(replacement, app.runtime.resources)
            assertFalse(replacement.closed)
            assertEquals(listOf("tap", "released"), actions)
        }
    }
}
