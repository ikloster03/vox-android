package ru.vox.assistant.data.explorer

import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.assistant.device.AppLauncher
import ru.vox.assistant.ui.assistant.OverlayStopDispatcher
import ru.vox.feature.a11y.ActionAutomationHooks
import ru.vox.feature.a11y.ActionOverlayWindowPolicy
import ru.vox.feature.a11y.ActionStopOverlayPolicy
import ru.vox.feature.a11y.explorer.ExplorerConfig
import ru.vox.feature.a11y.explorer.ExplorerNode
import ru.vox.feature.a11y.explorer.ExplorerScreenSnapshot
import ru.vox.feature.a11y.explorer.ExplorerTreeDriver

class AppExplorerBatchSessionTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        resetHooks()
    }

    @After
    fun tearDown() {
        scope.cancel()
        resetHooks()
    }

    private fun resetHooks() {
        ActionAutomationHooks.onStopRequested = {}
        ActionAutomationHooks.isExecutionRunning = { false }
        ActionAutomationHooks.onUserIntervention = {}
        ActionAutomationHooks.onAccessibilityDisconnected = {}
    }

    private class FakeDriver(
        private val targetPackage: String,
        private val nodeCount: Int = 1,
        private val navigates: Boolean = false,
        private val onClick: () -> Unit = {},
    ) : ExplorerTreeDriver {
        var clicks = 0
        private var title = "Home"

        override fun currentSnapshot(): ExplorerScreenSnapshot =
            ExplorerScreenSnapshot(
                packageName = targetPackage,
                title = title,
                nodes = (1..nodeCount).map { id ->
                    ExplorerNode(
                        id = id,
                        text = "Вкладка $id",
                        isClickable = true,
                        packageName = targetPackage,
                        left = 10,
                        top = 200,
                        right = 100,
                        bottom = 280,
                    )
                },
                statusBarBottomPx = 80,
            )

        override fun click(nodeId: Int): Boolean {
            clicks += 1
            if (navigates && title == "Home") title = "Child $nodeId"
            onClick()
            return true
        }

        override fun pressBack(): Boolean {
            title = "Home"
            return true
        }
        override fun settle() = Unit
        override fun openApp(packageName: String): Boolean = true
    }

    private fun queueOf(vararg pkgs: String): ExplorerBatchQueueBuilder.Result {
        val items = pkgs.mapIndexed { index, pkg ->
            ExplorerBatchQueueBuilder.QueueItem(
                packageName = pkg,
                appLabel = pkg.substringAfterLast('.'),
                categoryId = "cat$index",
            )
        }
        return ExplorerBatchQueueBuilder.Result(
            items = items,
            skips = emptyList(),
            estimatedDurationMs = items.size * 1_000L,
        )
    }

    private fun config(maxSteps: Int = 2) = ExplorerConfig(
        maxSteps = maxSteps,
        timeoutMs = 5_000L,
        foregroundPollMs = 0L,
        firstSnapshotTimeoutMs = 0L,
        firstSnapshotQuietMs = 0L,
        settleMinMs = 0L,
        settleMaxMs = 0L,
        settleQuietMs = 0L,
    )

    private inner class Harness(
        queue: ExplorerBatchQueueBuilder.Result,
        maxSteps: Int = 2,
        nodeCount: Int = 1,
        openOk: (String) -> Boolean = { true },
        onHome: (Int) -> Unit = {},
        onClick: (String) -> Unit = {},
        clock: () -> Long = { 1_000L },
        navigates: Boolean = false,
    ) {
        val opened = mutableListOf<String>()
        val spoken = mutableListOf<String>()
        val returned = mutableListOf<String>()
        val drivers = mutableMapOf<String, FakeDriver>()
        val summaryStore = ExplorerBatchSummaryStore(File(tmp.root, "summary.json"))
        var a11yAlive = true
        var overlayVisible = false
        var homeCalls = 0

        val batch = AppExplorerBatchSession(
            store = AppUiMapStore(File(tmp.root, AppUiMapStore.FILE_NAME)),
            scope = scope,
            buildQueue = { queue },
            openApp = { pkg ->
                opened += pkg
                AppLauncher.LaunchResult(openOk(pkg), "launch", pkg)
            },
            goHome = {
                homeCalls += 1
                onHome(homeCalls)
                true
            },
            isA11yAlive = { a11yAlive },
            driverFactory = { pkg ->
                FakeDriver(pkg, nodeCount, navigates) { onClick(pkg) }.also { drivers[pkg] = it }
            },
            setOverlay = { overlayVisible = it.visible && !it.paused },
            hideOverlay = { overlayVisible = false },
            speak = { spoken += it },
            returnToExplorerList = { returned += it },
            writeSummaryFile = { summary ->
                File(tmp.root, "batch.txt").also {
                    it.writeText(ExplorerBatchSummaryFormatter.format(summary))
                }
            },
            localeIsRu = { true },
            launchDispatcher = Dispatchers.Unconfined,
            exploreDispatcher = Dispatchers.Unconfined,
            explorerConfig = { config(maxSteps) },
            betweenAppDelayMs = 0L,
            clockMs = clock,
            summaryStore = summaryStore,
        )
    }

    private fun singleExplorer(driver: ExplorerTreeDriver) = AppExplorerSession(
        store = AppUiMapStore(File(tmp.root, "single.json")),
        scope = scope,
        openApp = { pkg -> AppLauncher.LaunchResult(true, "ok", pkg) },
        driverFactory = { driver },
        setOverlay = {},
        hideOverlay = {},
        speakCompletion = {},
        returnToExplorerList = {},
        localeIsRu = { true },
        launchDispatcher = Dispatchers.Unconfined,
        exploreDispatcher = Dispatchers.Unconfined,
        explorerConfig = { config(maxSteps = 5) },
    )

    @Test
    fun success_runsAllSequentially_andWritesSummary() {
        val h = Harness(queueOf("com.a", "com.b"))
        h.batch.start()
        val state = h.batch.state.value
        assertFalse(state.running)
        assertEquals(ExplorerBatchStatus.COMPLETED, state.batchStatus)
        assertEquals(listOf("com.a", "com.b"), h.opened)
        assertEquals(2, state.results.size)
        assertEquals(2, h.homeCalls)
        assertEquals("Исследую 1 из 2: a", h.spoken.first())
        assertEquals(ExplorerBatchStatus.COMPLETED, h.summaryStore.load()!!.batchStatus)
        assertNotNull(state.summaryFile)
        assertFalse(h.overlayVisible)
    }

    @Test
    fun failureContinuesToNextApp() {
        val h = Harness(
            queueOf("com.bad", "com.good"),
            maxSteps = 10,
            openOk = { it != "com.bad" },
            navigates = true,
        )
        h.batch.start()
        val results = h.batch.state.value.results
        assertEquals(ExplorerBatchStatus.COMPLETED_WITH_ERRORS, h.batch.state.value.batchStatus)
        assertEquals(ExplorerBatchAppStatus.FAILED, results[0].status)
        assertEquals(ExplorerBatchAppStatus.COMPLETED, results[1].status)
        assertEquals(listOf("com.bad", "com.bad", "com.good"), h.opened)
        assertEquals(
            mapOf("FAILED" to 1, "COMPLETED" to 1),
            h.batch.state.value.summary!!.statusCounts,
        )
    }

    @Test
    fun skippedApps_areListedInSummaryAndReport() {
        val queue = queueOf("com.a").copy(
            skips = listOf(
                ExplorerBatchQueueBuilder.Skip(
                    "tasks",
                    "ru.vox.assistant",
                    ExplorerBatchQueueBuilder.SkipReason.VOX_BUILTIN,
                    "vox_builtin",
                ),
                ExplorerBatchQueueBuilder.Skip(
                    "mail",
                    null,
                    ExplorerBatchQueueBuilder.SkipReason.UNASSIGNED,
                    "unassigned",
                ),
            ),
        )
        val h = Harness(queue)
        h.batch.start()
        val summary = h.summaryStore.load()!!
        assertEquals(listOf("vox_self", "not_assigned"), summary.skipped.map { it.reason })
        val report = h.batch.state.value.summaryFile!!.readText()
        assertTrue(report.contains("category=tasks pkg=ru.vox.assistant reason=vox_self"))
        assertTrue(report.contains("category=mail reason=not_assigned"))
    }

    @Test
    fun explorerScreenStop_stopsQueueImmediately() {
        lateinit var h: Harness
        h = Harness(
            queueOf("com.first", "com.next", "com.third"),
            onHome = { n -> if (n == 2) h.batch.stop() },
        )
        h.batch.start()
        assertEquals(listOf("com.first"), h.opened)
        assertEquals(ExplorerBatchStatus.CANCELLED, h.batch.state.value.batchStatus)
        assertEquals(1, h.batch.state.value.results.size)
        assertFalse(h.overlayVisible)
    }

    @Test
    fun overlayStopButton_cancelsWholeBatchThroughSharedStopPath() {
        var savedAtStop: ExplorerBatchSummary? = null
        var overlayAtStop: Boolean? = null
        lateinit var h: Harness
        h = Harness(
            queueOf("com.first", "com.second", "com.third"),
            maxSteps = 5,
            nodeCount = 3,
            onClick = { pkg ->
                if (pkg == "com.second") {
                    assertTrue(h.overlayVisible)
                    // The VoxActionStop window click handler invokes this hook.
                    ActionAutomationHooks.onStopRequested()
                    savedAtStop = h.summaryStore.load()
                    overlayAtStop = h.overlayVisible
                }
            },
        )
        var agentStops = 0
        var selfCheckStops = 0
        OverlayStopDispatcher.install(
            stopAgent = { agentStops += 1 },
            explorer = singleExplorer(FakeDriver("com.unused")),
            batch = h.batch,
            stopSelfCheck = { selfCheckStops += 1 },
        )

        h.batch.start()

        assertEquals(1, agentStops)
        assertEquals(1, selfCheckStops)
        assertEquals(false, overlayAtStop)
        assertEquals(ExplorerBatchStatus.CANCELLED, savedAtStop!!.batchStatus)
        assertEquals(2, savedAtStop!!.results.size)

        assertEquals(listOf("com.first", "com.second"), h.opened)
        assertEquals(1, h.drivers.getValue("com.second").clicks)
        val state = h.batch.state.value
        assertFalse(state.running)
        assertEquals(ExplorerBatchStatus.CANCELLED, state.batchStatus)
        val summary = h.summaryStore.load()!!
        assertEquals(ExplorerBatchStatus.CANCELLED, summary.batchStatus)
        assertEquals(3, summary.totalApps)
        assertEquals(ExplorerBatchAppStatus.CANCELLED, summary.results[1].status)
        assertEquals(OverlayStopDispatcher.REASON, summary.results[1].detail)
        assertTrue(state.summaryFile!!.readText().contains("batch_status=CANCELLED"))
        assertFalse(h.overlayVisible)
        assertEquals(2, h.spoken.size)
    }

    @Test
    fun overlayStopButton_stillCancelsSingleAppExplorer() {
        val h = Harness(queueOf("com.a"))
        val driver = FakeDriver("com.single", nodeCount = 3) {
            ActionAutomationHooks.onStopRequested()
        }
        val explorer = singleExplorer(driver)
        OverlayStopDispatcher.install(
            stopAgent = {},
            explorer = explorer,
            batch = h.batch,
            stopSelfCheck = {},
        )
        explorer.start("com.single", "Single")
        assertEquals(1, driver.clicks)
        assertFalse(explorer.state.value.running)
        assertEquals(ExplorerBatchStatus.IDLE, h.batch.state.value.batchStatus)
        assertNull(h.summaryStore.load())
    }

    @Test
    fun onlyOneStopWindowAndOneStopPathExist() {
        assertEquals("VoxActionStop", ActionStopOverlayPolicy.WINDOW_TITLE)
        assertTrue(ActionStopOverlayPolicy.isStopWindowTitle("VoxActionStop"))
        assertFalse(ActionStopOverlayPolicy.isStopWindowTitle(ActionOverlayWindowPolicy.WINDOW_TITLE))

        val sources = listOf(File("src/main/java"), File("../feature-a11y/src/main/java"))
            .onEach { assertTrue("Missing ${it.path}", it.isDirectory) }
            .flatMap { root -> root.walkTopDown().filter { it.extension == "kt" }.toList() }
        fun filesMatching(pattern: Regex) =
            sources.filter { pattern.containsMatchIn(it.readText()) }.map { it.name }.sorted()

        assertEquals(
            listOf("ActionHighlightOverlay.kt", "ActionStopOverlay.kt"),
            filesMatching(Regex("""windowManager\.addView\(""")),
        )
        assertEquals(listOf("ActionStopOverlayPolicy.kt"), filesMatching(Regex(""""Vox\w*Stop\w*"""")))
        assertEquals(
            listOf("ActionStopOverlay.kt"),
            filesMatching(Regex("""ActionAutomationHooks\.onStopRequested\(\)""")),
        )
        assertEquals(
            listOf("OverlayStopDispatcher.kt"),
            filesMatching(Regex("""onStopRequested\s*=""")),
        )
        val voxApp = sources.single { it.name == "VoxApp.kt" }.readText()
        assertTrue(voxApp.contains("OverlayStopDispatcher.install("))
        assertTrue(voxApp.contains("batch = appExplorerBatchSession"))
    }

    @Test
    fun userIntervention_cancelsBatchAndLeavesUserInPlace() {
        var runningDuringClick = false
        val h = Harness(
            queueOf("com.a", "com.b"),
            onClick = {
                runningDuringClick = ActionAutomationHooks.isExecutionRunning()
                ActionAutomationHooks.onUserIntervention()
            },
        )
        OverlayStopDispatcher.installBatchLifecycle(h.batch)
        h.batch.start()
        assertTrue(runningDuringClick)
        assertEquals(listOf("com.a"), h.opened)
        assertEquals(ExplorerBatchStatus.CANCELLED, h.batch.state.value.batchStatus)
        assertTrue(h.returned.isEmpty())
        assertFalse(ActionAutomationHooks.isExecutionRunning())
    }

    @Test
    fun a11yDeath_interruptsWithoutResume() {
        lateinit var h: Harness
        h = Harness(
            queueOf("com.a", "com.b", "com.c"),
            onHome = { n -> if (n == 2) h.a11yAlive = false },
        )
        h.batch.start()
        h.a11yAlive = true
        assertEquals(listOf("com.a"), h.opened)
        assertFalse(h.batch.state.value.running)
        assertEquals(ExplorerBatchStatus.INTERRUPTED, h.summaryStore.load()!!.batchStatus)
        assertTrue(h.returned.isEmpty())
    }

    @Test
    fun a11yDisconnectHook_interruptsBatch() {
        val h = Harness(
            queueOf("com.a", "com.b"),
            onClick = { ActionAutomationHooks.onAccessibilityDisconnected() },
        )
        OverlayStopDispatcher.installBatchLifecycle(h.batch)
        h.batch.start()
        assertEquals(listOf("com.a"), h.opened)
        val summary = h.summaryStore.load()!!
        assertEquals(ExplorerBatchStatus.INTERRUPTED, summary.batchStatus)
        assertEquals(ExplorerBatchAppStatus.INTERRUPTED, summary.results.single().status)
    }

    @Test
    fun processKill_recoversPartialSummaryAsInterrupted() {
        val store = ExplorerBatchSummaryStore(File(tmp.root, "summary.json"))
        store.save(
            ExplorerBatchSummary(
                batchStatus = ExplorerBatchStatus.RUNNING,
                results = listOf(
                    ExplorerBatchAppResult(
                        packageName = "com.a",
                        appLabel = "a",
                        categoryId = "cat0",
                        status = ExplorerBatchAppStatus.COMPLETED,
                    ),
                ),
                startedAtMs = 1L,
                finishedAtMs = 2L,
                totalApps = 3,
            ),
        )
        val h = Harness(queueOf("com.a"))
        val state = h.batch.state.value
        assertFalse(state.running)
        assertEquals(ExplorerBatchStatus.INTERRUPTED, state.batchStatus)
        assertEquals(1, state.results.size)
        assertTrue(h.opened.isEmpty())
        assertEquals(ExplorerBatchStatus.INTERRUPTED, store.load()!!.batchStatus)
    }

    @Test
    fun stall_isRecordedAsFailedAndQueueContinues() {
        val h = Harness(queueOf("com.a", "com.b"), maxSteps = 30, nodeCount = 20)
        h.batch.start()
        val results = h.batch.state.value.results
        assertEquals(2, results.size)
        assertEquals(ExplorerBatchAppStatus.FAILED, results[0].status)
        assertEquals(ExplorerBatchDriver.STALL_REASON, results[0].detail)
        assertTrue(h.drivers.getValue("com.a").clicks < 20)
        assertEquals(ExplorerBatchStatus.COMPLETED_WITH_ERRORS, h.batch.state.value.batchStatus)
    }

    @Test
    fun timeout_isRecordedAndQueueContinues() {
        var now = 1_000L
        val h = Harness(
            queueOf("com.a", "com.b"),
            maxSteps = 20,
            nodeCount = 3,
            onClick = { pkg -> if (pkg == "com.a") now += 6_000L },
            clock = { now },
            navigates = true,
        )
        h.batch.start()
        val results = h.batch.state.value.results
        assertEquals(ExplorerBatchAppStatus.BUDGET_REACHED, results[0].status)
        assertEquals("timeout", results[0].detail)
        assertEquals(ExplorerBatchAppStatus.COMPLETED, results[1].status)
    }
}
