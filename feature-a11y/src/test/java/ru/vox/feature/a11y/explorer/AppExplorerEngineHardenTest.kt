package ru.vox.feature.a11y.explorer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression scenarios from the Xiaomi 17 / HyperOS batch report.
 */
class AppExplorerEngineHardenTest {

    private var now = 0L

    private fun node(id: Int, text: String, pkg: String, clickable: Boolean = true) = ExplorerNode(
        id = id,
        text = text,
        isClickable = clickable,
        packageName = pkg,
        left = 20,
        top = 200 + id * 90,
        right = 200,
        bottom = 280 + id * 90,
    )

    /** Small app graph: screen title -> (label -> next screen title or "ext:pkg"). */
    private inner class GraphDriver(
        val target: String,
        val graph: Map<String, Map<String, String?>>,
    ) : ExplorerTreeDriver {
        var screen = graph.keys.first()
        var foreground: String? = target
        var emptyUntil = 0L
        var readyOnRelaunch = false
        var backRestores = true
        var relaunchWorks = true
        var relaunches = 0
        var backs = 0
        val clicks = mutableListOf<String>()
        val foreignClicks = mutableListOf<String>()
        private val stack = ArrayDeque<String>()

        private fun labels() = graph[screen].orEmpty().keys.toList()

        override fun currentSnapshot(): ExplorerScreenSnapshot {
            val pkg = foreground
            val nodes = when {
                pkg != target -> listOf(node(1, "Foreign", pkg ?: "none"))
                now < emptyUntil -> emptyList()
                else -> labels().mapIndexed { i, label -> node(i + 1, label, target) }
            }
            return ExplorerScreenSnapshot(pkg, title = screen, nodes = nodes, statusBarBottomPx = 80)
        }

        override fun click(nodeId: Int): Boolean {
            if (foreground != target) {
                foreignClicks += foreground.orEmpty()
                return false
            }
            val label = labels()[nodeId - 1]
            clicks += label
            val next = graph[screen]?.get(label) ?: return true
            if (next.startsWith("ext:")) {
                foreground = next.removePrefix("ext:")
            } else {
                stack.addLast(screen)
                screen = next
            }
            return true
        }

        override fun pressBack(): Boolean {
            backs += 1
            if (foreground != target) {
                if (backRestores) foreground = target
            } else if (stack.isNotEmpty()) {
                screen = stack.removeLast()
            } else {
                foreground = "com.miui.home"
            }
            return true
        }

        override fun settle() = Unit

        override fun openApp(packageName: String): Boolean {
            relaunches += 1
            if (!relaunchWorks) return false
            if (readyOnRelaunch) emptyUntil = 0L
            foreground = packageName
            screen = graph.keys.first()
            stack.clear()
            return true
        }

        override fun uiEventCount(): Long = 0L
    }

    private fun run(driver: ExplorerTreeDriver, pkg: String, maxSteps: Int = 30) = AppExplorerEngine(
        driver = driver,
        config = ExplorerConfig.forStepBudget(maxSteps).copy(maxSteps = maxSteps),
        clockMs = { now },
        sleepMs = { now += it },
    ).explore(pkg, pkg, 1L, "1")

    private val clockGraph = mapOf(
        "Clock" to mapOf("Alarm" to "Alarms", "Timer" to "Timers"),
        "Alarms" to mapOf("Weekdays" to null),
        "Timers" to mapOf("Presets" to null),
    )

    @Test
    fun clock_waitsForLateWindowContent() {
        val driver = GraphDriver("com.android.deskclock", clockGraph).apply { emptyUntil = 1_200L }
        val draft = run(driver, "com.android.deskclock")
        assertEquals(ExplorationStatus.COMPLETED, draft.status)
        assertEquals(0, driver.relaunches)
        assertEquals(3, draft.screens.size)
        assertTrue("Weekdays" in driver.clicks)
        assertEquals(300L, draft.settleAvgMs)
    }

    @Test
    fun clock_relaunchesOnceWhenFirstWindowStaysEmpty() {
        val driver = GraphDriver("com.android.deskclock", clockGraph).apply {
            emptyUntil = Long.MAX_VALUE
            readyOnRelaunch = true
        }
        val draft = run(driver, "com.android.deskclock")
        assertEquals(1, driver.relaunches)
        assertEquals(ExplorationStatus.COMPLETED, draft.status)
    }

    @Test
    fun clock_failsOnlyAfterOneRelaunch() {
        val driver = GraphDriver("com.android.deskclock", clockGraph).apply { emptyUntil = Long.MAX_VALUE }
        val draft = run(driver, "com.android.deskclock")
        assertEquals(ExplorationStatus.FAILED, draft.status)
        assertEquals("empty_target_snapshot", draft.cancelReason)
        assertEquals(1, driver.relaunches)
        assertTrue(driver.clicks.isEmpty())
        assertTrue(now >= 10_000L)
    }

    @Test
    fun externalEdges_areDeadEndsAndNeverActedOn() {
        val driver = GraphDriver(
            "org.telegram.messenger.web",
            mapOf(
                "Home" to mapOf(
                    "Share" to "ext:com.android.intentresolver",
                    "Website" to "ext:com.yandex.browser",
                    "Camera" to "ext:com.google.android.permissioncontroller",
                    "Chats" to "Chats",
                    "Settings" to "Settings",
                ),
                "Chats" to mapOf("Website" to "ext:com.yandex.browser", "Folders" to null),
                "Settings" to mapOf("Website" to "ext:com.yandex.browser", "Theme" to null),
            ),
        ).apply { backRestores = false }
        val draft = run(driver, "org.telegram.messenger.web")
        assertEquals(ExplorationStatus.COMPLETED, draft.status)
        assertEquals(1, driver.clicks.count { it == "Website" })
        assertTrue(driver.foreignClicks.isEmpty())
        assertEquals(setOf("Share", "Website", "Camera"), draft.externalExits.toSet())
        assertEquals(3, draft.recoveries)
    }

    @Test
    fun lostApp_afterBackAndRelaunch() {
        val driver = GraphDriver("ru.yandex.music", mapOf("Home" to mapOf("Link" to "ext:com.android.chrome")))
            .apply {
                backRestores = false
                relaunchWorks = false
            }
        val draft = run(driver, "ru.yandex.music")
        assertEquals(ExplorationStatus.LOST_APP, draft.status)
        assertEquals(2, driver.backs)
        assertEquals(2, driver.relaunches)
        assertEquals(1, draft.recoveries)
        assertEquals(1, draft.screens.size)
    }

    @Test
    fun inAppShareSheet_isDeadEnd() {
        val driver = GraphDriver(
            "com.demo",
            mapOf(
                "Home" to mapOf("Invite" to "Поделиться", "Tabs" to "Tabs"),
                "Поделиться" to mapOf("Telegram" to null),
                "Tabs" to mapOf("One" to null),
            ),
        )
        val draft = run(driver, "com.demo")
        assertFalse("Telegram" in driver.clicks)
        assertTrue("Invite" in draft.externalExits)
        assertTrue(draft.screens.none { it.title == "Поделиться" })
    }

    @Test
    fun budgetReached_stopsExactlyAtBudget() {
        val home = (1..20).associate { "Item $it" to "Screen $it" }
        val graph = mapOf("Home" to home) + (1..20).associate { "Screen $it" to mapOf("Detail $it" to null) }
        val draft = run(GraphDriver("com.android.contacts", graph), "com.android.contacts", maxSteps = 30)
        assertEquals(ExplorationStatus.BUDGET_REACHED, draft.status)
        assertEquals(30, draft.stepsTaken)
    }

    @Test
    fun ottai_singleNoOpControl_isNothingToExplore() {
        val draft = run(GraphDriver("com.ottai.seas", mapOf("Ottai" to mapOf("Splash" to null))), "com.ottai.seas")
        assertEquals(ExplorationStatus.NOTHING_TO_EXPLORE, draft.status)
        assertEquals(1, draft.stepsTaken)
        assertEquals("no_actionable_nodes", draft.cancelReason)
    }

    @Test
    fun weatherPlugin_withoutControls_isNothingToExplore() {
        val pkg = "ru.yandex.weatherplugin"
        val driver = object : ExplorerTreeDriver {
            override fun currentSnapshot() = ExplorerScreenSnapshot(
                pkg,
                title = "Weather",
                nodes = listOf(node(1, "+5°", pkg, clickable = false)),
            )
            override fun click(nodeId: Int) = error("nothing to click")
            override fun pressBack() = error("no back at root")
            override fun settle() = Unit
        }
        val draft = run(driver, pkg)
        assertEquals(ExplorationStatus.NOTHING_TO_EXPLORE, draft.status)
        assertEquals(0, draft.stepsTaken)
    }

    @Test
    fun stepBudgetConfig_scalesTimeLimit() {
        assertEquals(30, ExplorerConfig().maxSteps)
        val big = ExplorerConfig.forStepBudget(100)
        assertEquals(100, big.maxSteps)
        assertTrue(big.timeoutMs > ExplorerConfig.forStepBudget(30).timeoutMs)
        assertEquals(60, ExplorerConfig.sanitizeMaxSteps(55))
    }
}
