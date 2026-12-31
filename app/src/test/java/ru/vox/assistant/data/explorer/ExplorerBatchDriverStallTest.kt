package ru.vox.assistant.data.explorer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.feature.a11y.explorer.AppExplorerEngine
import ru.vox.feature.a11y.explorer.AppUiMapDraft
import ru.vox.feature.a11y.explorer.ExplorationStatus
import ru.vox.feature.a11y.explorer.ExplorerConfig
import ru.vox.feature.a11y.explorer.ExplorerNode
import ru.vox.feature.a11y.explorer.ExplorerScreenSnapshot
import ru.vox.feature.a11y.explorer.ExplorerTapOutcome
import ru.vox.feature.a11y.explorer.ExplorerTreeDriver

class ExplorerBatchDriverStallTest {

    private val pkg = "com.ottai.seas"

    /** CGM-like app: glucose, timer and chart change on every read. */
    private inner class OttaiDriver(private val navigates: Boolean) : ExplorerTreeDriver {
        var tick = 0
        var screen = 0
        val taps = mutableListOf<Int>()

        override fun currentSnapshot(): ExplorerScreenSnapshot {
            tick += 1
            val glucose = "6.${tick % 10}"
            val nodes = mutableListOf(
                ExplorerNode(id = 1, text = glucose, className = "TextView", packageName = pkg),
                ExplorerNode(
                    id = 2,
                    text = "${tick % 60} min ago",
                    className = "TextView",
                    viewIdResourceName = "last_update",
                    packageName = pkg,
                ),
                ExplorerNode(
                    id = 3,
                    contentDescription = "Glucose chart $glucose",
                    className = "LineChart",
                    viewIdResourceName = "glucose_chart",
                    packageName = pkg,
                ),
                ExplorerNode(
                    id = 4,
                    text = "Trend $tick",
                    className = "TextView",
                    isLiveRegion = true,
                    packageName = pkg,
                ),
                ExplorerNode(id = 5, className = "ProgressBar", text = "$tick%", packageName = pkg),
            )
            // Chart ticks appear and disappear.
            repeat(tick % 4) { i ->
                nodes += ExplorerNode(id = 50 + i, text = "${i * 2}:00", className = "TextView", packageName = pkg)
            }
            val controls = if (navigates) listOf("Home", "History", "Trends", "Profile") else
                ('a'..'t').map { "Item $it" }
            controls.forEachIndexed { i, name ->
                nodes += ExplorerNode(
                    id = 10 + i,
                    text = name,
                    className = "Button",
                    viewIdResourceName = if (navigates) "tab_$i" else "item_$i",
                    isClickable = true,
                    packageName = pkg,
                    left = 20,
                    top = 200 + i * 60,
                    right = 400,
                    bottom = 250 + i * 60,
                )
            }
            if (screen != 0) {
                nodes += ExplorerNode(
                    id = 90,
                    text = "Section $screen",
                    className = "RecyclerView",
                    viewIdResourceName = "section_$screen",
                    isScrollable = true,
                    packageName = pkg,
                )
            }
            return ExplorerScreenSnapshot(packageName = pkg, title = glucose, nodes = nodes)
        }

        override fun click(nodeId: Int): Boolean {
            taps += nodeId
            if (navigates) screen = nodeId - 10
            return true
        }

        override fun pressBack(): Boolean {
            screen = 0
            return true
        }

        override fun settle() = Unit
        override fun openApp(packageName: String): Boolean = true
    }

    private fun run(fake: ExplorerTreeDriver): Pair<ExplorerBatchDriver, AppUiMapDraft> {
        val driver = ExplorerBatchDriver(delegate = fake, stopReason = { null })
        val engine = AppExplorerEngine(
            driver = driver,
            config = ExplorerConfig(
                maxSteps = 30,
                foregroundWaitMs = 0L,
                firstSnapshotTimeoutMs = 0L,
                settleMinMs = 0L,
                settleMaxMs = 0L,
            ),
            clockMs = { 0L },
        )
        driver.engine = engine
        return driver to engine.explore(pkg, "Ottai", 1L, "1")
    }

    @Test
    fun ottaiLiveContent_doesNotFalseStall() {
        val (driver, draft) = run(OttaiDriver(navigates = true))
        assertNull(driver.stall)
        assertEquals(4, draft.screens.size)
        assertTrue(draft.screens.sumOf { it.transitions.size } >= 3)
        assertTrue(draft.status != ExplorationStatus.FAILED)
    }

    @Test
    fun textChurnWithoutNewScreens_isGenuineStall() {
        val (driver, draft) = run(OttaiDriver(navigates = false))
        assertNotNull(driver.stall)
        assertEquals(1, draft.screens.size)
        assertEquals(ExplorationStatus.FAILED, draft.status)
        assertEquals(ExplorerBatchDriver.STALL_REASON, draft.cancelReason)
    }

    @Test
    fun newRecipeResetsNoProgressStreak() {
        val driver = ExplorerBatchDriver(OttaiDriver(navigates = false), { null }, noProgressLimit = 3)
        val idle = ExplorerTapOutcome("s", "a", progressed = false)
        repeat(2) { driver.onTapSettled(idle) }
        driver.onTapSettled(idle.copy(progressed = true))
        repeat(2) { driver.onTapSettled(idle) }
        assertNull(driver.stall)
        driver.onTapSettled(idle)
        assertNotNull(driver.stall)
    }
}
