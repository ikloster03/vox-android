package ru.vox.assistant.data.explorer

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.assistant.device.AppLauncher
import ru.vox.feature.a11y.OverlayHighlightState
import ru.vox.feature.a11y.explorer.ExplorerConfig
import ru.vox.feature.a11y.explorer.ExplorerNode
import ru.vox.feature.a11y.explorer.ExplorerScreenSnapshot
import ru.vox.feature.a11y.explorer.ExplorerTreeDriver

class AppExplorerSessionTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private lateinit var scope: CoroutineScope

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private class RecordingDriver(
        private val targetPackage: String = "com.demo",
    ) : ExplorerTreeDriver {
        var clickCount = 0
        var backCount = 0
        var openAppCount = 0

        private val homeNodes = listOf(
            ExplorerNode(
                id = 1,
                text = "Чаты",
                isClickable = true,
                packageName = targetPackage,
                left = 20,
                top = 300,
                right = 120,
                bottom = 380,
            ),
        )

        override fun currentSnapshot(): ExplorerScreenSnapshot =
            ExplorerScreenSnapshot(
                packageName = targetPackage,
                title = "Home",
                nodes = homeNodes,
                statusBarBottomPx = 100,
            )

        override fun click(nodeId: Int): Boolean {
            clickCount += 1
            return true
        }

        override fun pressBack(): Boolean {
            backCount += 1
            return true
        }

        override fun settle() = Unit

        override fun openApp(packageName: String): Boolean {
            openAppCount += 1
            return true
        }
    }

    @Test
    fun overlayTurnsOnAtStartAndOffInFinally_withCompletionCallbacks() {
        val overlays = mutableListOf<OverlayHighlightState>()
        var hideCount = 0
        val banners = mutableListOf<String>()
        val spoken = mutableListOf<String>()
        val done = CountDownLatch(1)
        val driver = RecordingDriver()

        val session = AppExplorerSession(
            store = AppUiMapStore(File(tmp.root, AppUiMapStore.FILE_NAME)),
            scope = scope,
            openApp = { pkg -> AppLauncher.LaunchResult(true, "ok", pkg) },
            driverFactory = { driver },
            setOverlay = { overlays += it },
            hideOverlay = { hideCount += 1 },
            speakCompletion = {
                spoken += it
                done.countDown()
            },
            returnToExplorerList = { banners += it },
            versionCodeOf = { 1L },
            versionNameOf = { "1" },
            localeIsRu = { true },
            launchDispatcher = Dispatchers.Unconfined,
            exploreDispatcher = Dispatchers.Unconfined,
            explorerConfig = {
                ExplorerConfig(
                    maxSteps = 4,
                    timeoutMs = 5_000L,
                    foregroundWaitMs = 0L,
                    firstSnapshotTimeoutMs = 0L,
                    settleMaxMs = 0L,
                    settleMinMs = 0L,
                )
            },
        )

        session.start("com.demo", "Demo")
        assertTrue(
            "completion callbacks should fire",
            done.await(5, TimeUnit.SECONDS),
        )

        assertTrue(overlays.isNotEmpty())
        assertTrue(overlays.first().visible)
        assertTrue(overlays.first().label!!.contains("Исследую") || overlays.first().label!!.contains("Demo"))
        assertTrue("overlay must hide in finally", hideCount >= 1)
        assertFalse(session.state.value.running)
        assertNotNull(session.state.value.completionBanner)
        assertTrue(banners.isNotEmpty())
        assertTrue(spoken.isNotEmpty())
        assertTrue(spoken.first().contains("Demo") || spoken.first().contains("экранов"))
    }

    @Test
    fun hideOverlayOnErrorStillReturnsToList() {
        val hides = mutableListOf<Int>()
        val banners = mutableListOf<String>()
        val done = CountDownLatch(1)

        val session = AppExplorerSession(
            store = AppUiMapStore(File(tmp.root, "maps2.json")),
            scope = scope,
            openApp = { AppLauncher.LaunchResult(false, "launch failed", null) },
            driverFactory = { error("driver should not be created") },
            setOverlay = { },
            hideOverlay = { hides += 1 },
            speakCompletion = { done.countDown() },
            returnToExplorerList = { banners += it },
            localeIsRu = { true },
            launchDispatcher = Dispatchers.Unconfined,
            exploreDispatcher = Dispatchers.Unconfined,
        )

        session.start("com.demo", "Demo")
        assertTrue(done.await(3, TimeUnit.SECONDS))
        assertTrue(hides.isNotEmpty())
        assertEquals(1, banners.size)
        assertTrue(banners.first().contains("Demo") || banners.first().contains("не удалось"))
    }

    @Test
    fun stopHidesOverlay() {
        var hideCount = 0
        val session = AppExplorerSession(
            store = AppUiMapStore(File(tmp.root, "maps3.json")),
            scope = scope,
            openApp = {
                Thread.sleep(200)
                AppLauncher.LaunchResult(true, "ok", "com.demo")
            },
            driverFactory = { RecordingDriver() },
            setOverlay = { },
            hideOverlay = { hideCount += 1 },
            speakCompletion = { },
            returnToExplorerList = { },
            launchDispatcher = Dispatchers.Unconfined,
            exploreDispatcher = Dispatchers.Unconfined,
            explorerConfig = {
                ExplorerConfig(
                    maxSteps = 1,
                    foregroundWaitMs = 0L,
                    firstSnapshotTimeoutMs = 0L,
                    settleMaxMs = 0L,
                    settleMinMs = 0L,
                )
            },
        )
        session.start("com.demo", "Demo")
        session.stop("user_stop")
        assertTrue(hideCount >= 1)
        assertFalse(session.state.value.running)
    }
}
