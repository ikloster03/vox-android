package ru.vox.assistant.data.scenarios

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.data.scenarios.ScenarioType

@OptIn(ExperimentalCoroutinesApi::class)
class ScenarioBatchSessionTest {

    private fun def(
        id: String,
        mutating: Boolean = false,
        cleanup: String? = null,
        creates: String? = null,
        deletes: String? = null,
    ) = ScenarioDefinition(
        id = id,
        categoryId = "clocks",
        titleRu = id,
        titleEn = id,
        type = ScenarioType.BUILTIN,
        prompt = id,
        mutating = mutating,
        cleanupScenarioId = cleanup,
        createsArtifactLabel = creates,
        deletesArtifactLabel = deletes,
    )

    private fun item(definition: ScenarioDefinition) = ScenarioQueueBuilder.QueueItem(
        scenario = Scenario(definition, enabled = true),
        packageName = "com.android.deskclock",
        appLabel = "Clock",
        categoryId = "clocks",
    )

    private fun session(
        scope: TestScope,
        items: List<ScenarioQueueBuilder.QueueItem>,
        execute: suspend (ScenarioQueueBuilder.QueueItem, ScenarioBatchSession.RunContext) -> ScenarioResult,
        resolveCleanup: (String) -> ScenarioDefinition? = { null },
    ): ScenarioBatchSession {
        val dispatcher = UnconfinedTestDispatcher(scope.testScheduler)
        return ScenarioBatchSession(
            scope = scope,
            buildQueue = {
                ScenarioQueueBuilder.Result(
                    items = items,
                    skips = emptyList(),
                    estimatedDurationMs = 1L,
                )
            },
            executeScenario = execute,
            writeSummaryFile = { null },
            launchDispatcher = dispatcher,
            workDispatcher = dispatcher,
            betweenDelayMs = 0L,
            resolveCleanup = resolveCleanup,
        )
    }

    @Test
    fun pass_recordsPassed() = runTest {
        val definition = def("ok")
        val s = session(
            scope = this,
            items = listOf(item(definition)),
            execute = { q, _ ->
                ScenarioResult(
                    scenarioId = q.scenario.id,
                    categoryId = q.categoryId,
                    packageName = q.packageName,
                    appLabel = q.appLabel,
                    status = ScenarioRunStatus.PASSED,
                )
            },
        )
        assertTrue(s.start(userConfirmedDeletes = true))
        advanceUntilIdle()
        assertEquals(ScenarioBatchStatus.COMPLETED, s.state.value.batchStatus)
        assertEquals(ScenarioRunStatus.PASSED, s.state.value.results.single().status)
    }

    @Test
    fun fail_continuesAndAggregatesErrors() = runTest {
        val a = def("a")
        val b = def("b")
        val s = session(
            scope = this,
            items = listOf(item(a), item(b)),
            execute = { q, _ ->
                ScenarioResult(
                    scenarioId = q.scenario.id,
                    categoryId = q.categoryId,
                    packageName = q.packageName,
                    appLabel = q.appLabel,
                    status = if (q.scenario.id == "a") {
                        ScenarioRunStatus.FAILED
                    } else {
                        ScenarioRunStatus.PASSED
                    },
                )
            },
        )
        s.start(userConfirmedDeletes = true)
        advanceUntilIdle()
        assertEquals(ScenarioBatchStatus.COMPLETED_WITH_ERRORS, s.state.value.batchStatus)
        assertEquals(2, s.state.value.results.size)
    }

    @Test
    fun stop_cancelsRemaining() = runTest {
        val calls = AtomicInteger(0)
        val items = listOf(item(def("1")), item(def("2")), item(def("3")))
        lateinit var s: ScenarioBatchSession
        s = session(
            scope = this,
            items = items,
            execute = { q, ctx ->
                calls.incrementAndGet()
                if (q.scenario.id == "1") s.stop(reason = "test")
                ScenarioResult(
                    scenarioId = q.scenario.id,
                    categoryId = q.categoryId,
                    packageName = q.packageName,
                    appLabel = q.appLabel,
                    status = if (ctx.isStopRequested()) {
                        ScenarioRunStatus.SKIPPED
                    } else {
                        ScenarioRunStatus.PASSED
                    },
                )
            },
        )
        s.start(userConfirmedDeletes = true)
        advanceUntilIdle()
        assertEquals(ScenarioBatchStatus.CANCELLED, s.state.value.batchStatus)
        assertTrue(calls.get() <= 2)
    }

    @Test
    fun cleanup_runsAfterFailure() = runTest {
        val create = def("create", mutating = true, cleanup = "cleanup", creates = "Vox тест")
        val cleanup = def("cleanup", mutating = true, deletes = "Vox тест")
        val seen = mutableListOf<String>()
        val s = session(
            scope = this,
            items = listOf(item(create)),
            execute = { q, ctx ->
                seen += q.scenario.id
                if (q.scenario.id == "create") {
                    ScenarioDeleteSafety.trackCreated(ctx.trackedArtifacts, "Vox тест")
                    ScenarioResult(
                        scenarioId = q.scenario.id,
                        categoryId = q.categoryId,
                        packageName = q.packageName,
                        appLabel = q.appLabel,
                        status = ScenarioRunStatus.FAILED,
                        error = "boom",
                    )
                } else {
                    ScenarioResult(
                        scenarioId = q.scenario.id,
                        categoryId = q.categoryId,
                        packageName = q.packageName,
                        appLabel = q.appLabel,
                        status = ScenarioRunStatus.PASSED,
                    )
                }
            },
            resolveCleanup = { if (it == "cleanup") cleanup else null },
        )
        s.start(userConfirmedDeletes = true)
        advanceUntilIdle()
        assertTrue(seen.contains("create"))
        assertTrue(seen.contains("cleanup"))
        assertEquals(ScenarioCleanupStatus.PASSED, s.state.value.results.single().cleanupStatus)
    }

    @Test
    fun deleteConfirmation_requiredBeforeStart() = runTest {
        val create = def(
            "create",
            mutating = true,
            cleanup = "cleanup",
            creates = "X",
            deletes = "X",
        )
        val s = session(
            scope = this,
            items = listOf(item(create)),
            execute = { q, _ ->
                ScenarioResult(
                    scenarioId = q.scenario.id,
                    categoryId = q.categoryId,
                    packageName = q.packageName,
                    appLabel = q.appLabel,
                    status = ScenarioRunStatus.PASSED,
                )
            },
        )
        assertFalse(s.start(userConfirmedDeletes = false))
        assertTrue(s.state.value.pendingConfirmation != null)
        assertEquals(ScenarioBatchStatus.IDLE, s.state.value.batchStatus)
    }
}
