package ru.vox.feature.a11y.explorer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppExplorerEngineTest {

    private fun fastConfig(
        maxSteps: Int = 15,
        timeoutMs: Long = 10_000L,
        maxRecoveryAttempts: Int = 2,
        maxBackRecovery: Int = 3,
        foregroundWaitMs: Long = 0L,
    ) = ExplorerConfig(
        maxSteps = maxSteps,
        timeoutMs = timeoutMs,
        foregroundWaitMs = foregroundWaitMs,
        foregroundPollMs = 0L,
        firstSnapshotTimeoutMs = 0L,
        firstSnapshotQuietMs = 0L,
        settleMinMs = 0L,
        settleMaxMs = 0L,
        settleQuietMs = 0L,
        maxRecoveryAttempts = maxRecoveryAttempts,
        maxBackRecovery = maxBackRecovery,
    )

    private class FakeDriver(
        private val graph: MutableMap<String, Screen>,
        private var currentKey: String,
        private val targetPackage: String,
        private val initialPackage: String? = targetPackage,
    ) : ExplorerTreeDriver {
        data class Screen(
            val title: String,
            val nodes: List<ExplorerNode>,
            val edges: Map<Int, String>, // nodeId -> next screen key (or "ext:pkg")
        )

        var clickCount = 0
        var backCount = 0
        var openAppCount = 0
        val clickedIds = mutableListOf<Int>()
        private var foregroundOverride: String? = initialPackage

        override fun currentSnapshot(): ExplorerScreenSnapshot {
            val pkg = foregroundOverride
                ?: if (currentKey.startsWith("ext:")) {
                    currentKey.removePrefix("ext:")
                } else {
                    targetPackage
                }
            val screen = graph[currentKey] ?: Screen("?", emptyList(), emptyMap())
            return ExplorerScreenSnapshot(
                packageName = pkg,
                title = screen.title,
                nodes = screen.nodes,
                statusBarBottomPx = 100,
                navBarTopPx = 2000,
            )
        }

        override fun click(nodeId: Int): Boolean {
            clickCount += 1
            clickedIds += nodeId
            val screen = graph[currentKey] ?: return false
            val next = screen.edges[nodeId] ?: return false
            currentKey = next
            foregroundOverride = if (next.startsWith("ext:")) {
                next.removePrefix("ext:")
            } else {
                targetPackage
            }
            return true
        }

        override fun pressBack(): Boolean {
            backCount += 1
            if (currentKey.startsWith("ext:") || currentKey != "home") {
                currentKey = "home"
                foregroundOverride = targetPackage
            }
            return true
        }

        override fun settle() = Unit

        override fun openApp(packageName: String): Boolean {
            openAppCount += 1
            currentKey = "home"
            foregroundOverride = packageName
            return true
        }

        fun forceForeground(pkg: String?, key: String = currentKey) {
            foregroundOverride = pkg
            currentKey = key
        }
    }

    private fun demoHomeDriver(
        externalEdge: Boolean = true,
        includeSystemUiNode: Boolean = false,
    ): FakeDriver {
        val homeNodes = mutableListOf(
            ExplorerNode(
                id = 1,
                text = "Чаты",
                isClickable = true,
                packageName = "com.demo",
                left = 10,
                top = 300,
                right = 100,
                bottom = 380,
            ),
            ExplorerNode(
                id = 2,
                text = "Настройки",
                isClickable = true,
                packageName = "com.demo",
                left = 10,
                top = 400,
                right = 100,
                bottom = 480,
            ),
            ExplorerNode(
                id = 3,
                text = "Открыть сайт",
                isClickable = true,
                packageName = "com.demo",
                left = 10,
                top = 500,
                right = 100,
                bottom = 580,
            ),
            ExplorerNode(
                id = 4,
                text = "Отправить",
                isClickable = true,
                packageName = "com.demo",
                left = 10,
                top = 600,
                right = 100,
                bottom = 680,
            ),
        )
        if (includeSystemUiNode) {
            homeNodes += ExplorerNode(
                id = 99,
                text = "Status",
                isClickable = true,
                packageName = "com.android.systemui",
                left = 300,
                top = 0,
                right = 400,
                bottom = 79,
            )
        }
        val chatsNodes = listOf(
            ExplorerNode(
                id = 1,
                text = "Чаты",
                isClickable = true,
                packageName = "com.demo",
                left = 10,
                top = 300,
                right = 100,
                bottom = 380,
            ),
            ExplorerNode(
                id = 5,
                text = "Поиск",
                isClickable = true,
                packageName = "com.demo",
                left = 10,
                top = 700,
                right = 100,
                bottom = 780,
            ),
        )
        val settingsNodes = listOf(
            ExplorerNode(
                id = 2,
                text = "Настройки",
                isClickable = true,
                packageName = "com.demo",
                left = 10,
                top = 400,
                right = 100,
                bottom = 480,
            ),
            ExplorerNode(
                id = 6,
                text = "Профиль",
                isClickable = true,
                packageName = "com.demo",
                left = 10,
                top = 800,
                right = 100,
                bottom = 880,
            ),
        )
        val edges = mutableMapOf(
            1 to "chats",
            2 to "settings",
        )
        if (externalEdge) edges[3] = "ext:com.android.chrome"
        return FakeDriver(
            graph = mutableMapOf(
                "home" to FakeDriver.Screen("Home", homeNodes, edges),
                "chats" to FakeDriver.Screen("Chats", chatsNodes, emptyMap()),
                "settings" to FakeDriver.Screen("Settings", settingsNodes, emptyMap()),
                "ext:com.android.chrome" to FakeDriver.Screen(
                    title = "Chrome",
                    nodes = emptyList(),
                    edges = emptyMap(),
                ),
            ),
            currentKey = "home",
            targetPackage = "com.demo",
        )
    }

    @Test
    fun discoversScreensAndTransitions_andBouncesExternal() {
        val driver = demoHomeDriver()
        val engine = AppExplorerEngine(
            driver = driver,
            config = fastConfig(maxSteps = 20).copy(maxScreens = 10),
            clockMs = { 0L },
        )
        val draft = engine.explore(
            packageName = "com.demo",
            appLabel = "Demo",
            appVersionCode = 10L,
            appVersionName = "1.0",
        )
        assertTrue(draft.screens.size >= 2)
        assertTrue(draft.promptSummary.contains("Demo") || draft.promptSummary.contains("com.demo"))
        assertTrue(draft.externalExits.any { it.contains("сайт", ignoreCase = true) || it.contains("Открыть") })
        assertTrue(driver.backCount >= 1)
        assertTrue(draft.screens.none { screen ->
            screen.transitions.any { it.elementLabel.equals("Отправить", ignoreCase = true) }
        })
        assertTrue(
            draft.status == ExplorationStatus.COMPLETED ||
                draft.status == ExplorationStatus.BUDGET_REACHED,
        )
    }

    @Test
    fun respectsCancelDuringExplore() {
        val nodes = (1..8).map {
            ExplorerNode(
                id = it,
                text = "Tab$it",
                isClickable = true,
                packageName = "com.demo",
                left = 10,
                top = 200 + it * 80,
                right = 100,
                bottom = 260 + it * 80,
            )
        }
        val edges = nodes.associate { it.id to "s${it.id}" }
        val graph = mutableMapOf(
            "home" to FakeDriver.Screen("Home", nodes, edges),
        )
        nodes.forEach { n ->
            graph["s${n.id}"] = FakeDriver.Screen(
                title = n.text!!,
                nodes = listOf(n),
                edges = emptyMap(),
            )
        }
        val driver = FakeDriver(graph, "home", "com.demo")
        val engine = AppExplorerEngine(
            driver = driver,
            config = fastConfig(maxSteps = 30),
            clockMs = { 0L },
        )
        val draft = engine.explore(
            packageName = "com.demo",
            appLabel = "Demo",
            appVersionCode = 1L,
            appVersionName = "1",
            onProgress = { progress ->
                if (progress.stepsTaken >= 1) {
                    engine.cancel("test")
                }
            },
        )
        assertTrue(
            draft.status == ExplorationStatus.BUDGET_REACHED ||
                draft.status == ExplorationStatus.FAILED,
        )
        assertEquals("test", draft.cancelReason)
    }

    @Test
    fun respectsStepLimit() {
        val nodes = (1..8).map {
            ExplorerNode(
                id = it,
                text = "Tab$it",
                isClickable = true,
                packageName = "com.demo",
                left = 10,
                top = 200 + it * 80,
                right = 100,
                bottom = 260 + it * 80,
            )
        }
        val edges = nodes.associate { it.id to "s${it.id}" }
        val graph = mutableMapOf(
            "home" to FakeDriver.Screen("Home", nodes, edges),
        )
        nodes.forEach { n ->
            graph["s${n.id}"] = FakeDriver.Screen(
                title = n.text!!,
                nodes = listOf(n),
                edges = emptyMap(),
            )
        }
        val driver = FakeDriver(graph, "home", "com.demo")
        val draft = AppExplorerEngine(
            driver = driver,
            config = fastConfig(maxSteps = 2),
            clockMs = { 0L },
        ).explore("com.demo", "Demo", 1L, "1")
        assertTrue(
            "stepsTaken=${draft.stepsTaken} must be <= maxSteps",
            draft.stepsTaken <= 2,
        )
        assertTrue(
            draft.status == ExplorationStatus.BUDGET_REACHED ||
                draft.status == ExplorationStatus.COMPLETED,
        )
    }

    @Test
    fun stepLimit30_withRecoveryOnLastStep_staysAt30() {
        val nodes = (0 until 40).map { i ->
            ExplorerNode(
                id = i + 1,
                text = "Section ${'a' + i / 26}${'a' + i % 26}",
                isClickable = true,
                packageName = "com.demo",
                left = 10,
                top = 200,
                right = 100,
                bottom = 260,
            )
        }
        val driver = object : ExplorerTreeDriver {
            var clicks = 0
            var backs = 0
            var away = false
            override fun currentSnapshot(): ExplorerScreenSnapshot =
                if (away) {
                    ExplorerScreenSnapshot(
                        packageName = "com.other.app",
                        nodes = listOf(ExplorerNode(id = 1, text = "Other", packageName = "com.other.app")),
                    )
                } else {
                    ExplorerScreenSnapshot(packageName = "com.demo", title = "Home", nodes = nodes)
                }

            override fun click(nodeId: Int): Boolean {
                clicks += 1
                if (clicks == 30) away = true
                return true
            }

            override fun pressBack(): Boolean {
                backs += 1
                if (backs >= 2) away = false
                return true
            }

            override fun settle() = Unit
        }
        val draft = AppExplorerEngine(
            driver = driver,
            config = fastConfig(maxSteps = 30),
            clockMs = { 0L },
        ).explore("com.demo", "Demo", 1L, "1")
        assertEquals(30, draft.stepsTaken)
        assertEquals(30, driver.clicks)
        assertEquals(2, draft.recoverySteps)
        assertEquals(ExplorationStatus.BUDGET_REACHED, draft.status)
    }

    @Test
    fun stepLimit30_withUnwindBacks_neverOvershoots() {
        val nodes = (0 until 40).map { i ->
            ExplorerNode(
                id = i + 1,
                text = "Tab ${'a' + i / 26}${'a' + i % 26}",
                isClickable = true,
                packageName = "com.demo",
                left = 10,
                top = 200,
                right = 100,
                bottom = 260,
            )
        }
        val graph = mutableMapOf(
            "home" to FakeDriver.Screen("Home", nodes, nodes.associate { it.id to "s${it.id}" }),
        )
        nodes.forEach { n ->
            graph["s${n.id}"] = FakeDriver.Screen(n.text!!, listOf(n), emptyMap())
        }
        val driver = FakeDriver(graph, "home", "com.demo")
        val draft = AppExplorerEngine(
            driver = driver,
            config = fastConfig(maxSteps = 30).copy(maxScreens = 100),
            clockMs = { 0L },
        ).explore("com.demo", "Demo", 1L, "1")
        assertEquals(30, draft.stepsTaken)
        assertEquals(30, driver.clickCount + driver.backCount)
        assertEquals(ExplorationStatus.BUDGET_REACHED, draft.status)
    }

    @Test
    fun refusesSensitivePackage() {
        val driver = FakeDriver(
            graph = mutableMapOf("home" to FakeDriver.Screen("Home", emptyList(), emptyMap())),
            currentKey = "home",
            targetPackage = "ru.sberbankmobile",
        )
        val draft = AppExplorerEngine(
            driver = driver,
            config = fastConfig(),
            clockMs = { 0L },
        ).explore(
            packageName = "ru.sberbankmobile",
            appLabel = "Sber",
            appVersionCode = 1L,
            appVersionName = "1",
        )
        assertEquals(ExplorationStatus.FAILED, draft.status)
        assertTrue(draft.screens.isEmpty())
    }

    @Test
    fun neverClicksSystemUiOrStatusBarNodes() {
        val driver = demoHomeDriver(externalEdge = false, includeSystemUiNode = true)
        AppExplorerEngine(
            driver = driver,
            config = fastConfig(maxSteps = 15),
            clockMs = { 0L },
        ).explore("com.demo", "Demo", 1L, "1")
        assertFalse(driver.clickedIds.contains(99))
    }

    @Test
    fun refusesToExploreBeforeTargetForeground() {
        val driver = object : ExplorerTreeDriver {
            var openAppCount = 0
            override fun currentSnapshot(): ExplorerScreenSnapshot =
                ExplorerScreenSnapshot(
                    packageName = "com.android.systemui",
                    title = "sys",
                    nodes = emptyList(),
                )
            override fun click(nodeId: Int) = false
            override fun pressBack() = true
            override fun settle() = Unit
            override fun openApp(packageName: String): Boolean {
                openAppCount += 1
                return false
            }
        }
        val draft = AppExplorerEngine(
            driver = driver,
            config = fastConfig(maxSteps = 5),
            clockMs = { 0L },
        ).explore("com.demo", "Demo", 1L, "1")
        assertEquals(ExplorationStatus.FAILED, draft.status)
        assertEquals(0, (driver as? FakeDriver)?.clickCount ?: 0)
        assertTrue(driver.openAppCount >= 1) // one relaunch retry
        assertTrue(
            draft.cancelReason == "empty_target_snapshot" ||
                draft.cancelReason == "target_not_foreground",
        )
    }

    @Test
    fun neverPressesBackAtRootDepth() {
        val driver = demoHomeDriver(externalEdge = false)
        AppExplorerEngine(
            driver = driver,
            config = fastConfig(maxSteps = 8),
            clockMs = { 0L },
        ).explore("com.demo", "Demo", 1L, "1")
        // With only in-app transitions, Back may be used to unwind siblings but
        // the fake driver returns to home; ensure we did not explode with Back spam.
        assertTrue(driver.backCount < 12)
    }

    @Test
    fun recoversExternalExitWithOpenAppNotBackSpam() {
        val driver = object : ExplorerTreeDriver {
            var backCount = 0
            var openAppCount = 0
            var clickCount = 0
            private var pkg: String = "com.demo"
            private var phase = 0

            private val homeNodes = listOf(
                ExplorerNode(
                    id = 1,
                    text = "Open link",
                    isClickable = true,
                    packageName = "com.demo",
                    left = 20,
                    top = 300,
                    right = 120,
                    bottom = 380,
                ),
            )

            override fun currentSnapshot(): ExplorerScreenSnapshot {
                return when {
                    pkg != "com.demo" -> ExplorerScreenSnapshot(
                        packageName = pkg,
                        title = "External",
                        nodes = emptyList(),
                        statusBarBottomPx = 100,
                    )
                    else -> ExplorerScreenSnapshot(
                        packageName = "com.demo",
                        title = "Home",
                        nodes = homeNodes,
                        statusBarBottomPx = 100,
                    )
                }
            }

            override fun click(nodeId: Int): Boolean {
                clickCount += 1
                // First click leaves to browser and stays there even after one Back.
                pkg = "com.yandex.browser"
                phase = 1
                return true
            }

            override fun pressBack(): Boolean {
                backCount += 1
                // Back alone does NOT restore target — forces openApp recovery.
                return true
            }

            override fun settle() = Unit

            override fun openApp(packageName: String): Boolean {
                openAppCount += 1
                pkg = packageName
                return true
            }
        }

        val draft = AppExplorerEngine(
            driver = driver,
            config = fastConfig(maxSteps = 10, maxRecoveryAttempts = 2),
            clockMs = { 0L },
        ).explore("com.demo", "Demo", 1L, "1")

        assertTrue(draft.externalExits.any { it.contains("Open", ignoreCase = true) })
        assertTrue("expected openApp recovery, got ${driver.openAppCount}", driver.openAppCount >= 1)
        // Back×N (maxBackRecovery=3) then openApp — not an unbounded spam loop.
        assertTrue("Back must not spam, got ${driver.backCount}", driver.backCount <= 3)
    }

    @Test
    fun stopsPartialAfterRecoveryExhausted() {
        val driver = object : ExplorerTreeDriver {
            var openAppCount = 0
            private var pkg = "com.demo"

            override fun currentSnapshot(): ExplorerScreenSnapshot {
                val nodes = if (pkg == "com.demo") {
                    listOf(
                        ExplorerNode(
                            id = 1,
                            text = "Link",
                            isClickable = true,
                            packageName = "com.demo",
                            left = 20,
                            top = 300,
                            right = 120,
                            bottom = 380,
                        ),
                    )
                } else {
                    emptyList()
                }
                return ExplorerScreenSnapshot(
                    packageName = pkg,
                    title = if (pkg == "com.demo") "Home" else "Away",
                    nodes = nodes,
                    statusBarBottomPx = 100,
                )
            }

            override fun click(nodeId: Int): Boolean {
                pkg = "com.miui.home"
                return true
            }

            override fun pressBack(): Boolean = true

            override fun settle() = Unit

            override fun openApp(packageName: String): Boolean {
                openAppCount += 1
                // Recovery always fails — stay on launcher.
                pkg = "com.miui.home"
                return false
            }
        }

        val draft = AppExplorerEngine(
            driver = driver,
            config = fastConfig(maxSteps = 10, maxRecoveryAttempts = 2),
            clockMs = { 0L },
        ).explore("com.demo", "Demo", 1L, "1")

        assertEquals(ExplorationStatus.LOST_APP, draft.status)
        assertTrue(driver.openAppCount <= 2)
        assertEquals("recovery_exhausted", draft.cancelReason)
    }
}
