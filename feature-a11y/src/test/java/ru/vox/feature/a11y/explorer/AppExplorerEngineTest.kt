package ru.vox.feature.a11y.explorer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppExplorerEngineTest {

    private class FakeDriver(
        private val graph: Map<String, Screen>,
        private var currentKey: String,
        private val targetPackage: String,
    ) : ExplorerTreeDriver {
        data class Screen(
            val title: String,
            val nodes: List<ExplorerNode>,
            val edges: Map<Int, String>, // nodeId -> next screen key (or "external:pkg")
        )

        var clickCount = 0
        var backCount = 0

        override fun currentSnapshot(): ExplorerScreenSnapshot {
            val screen = graph.getValue(currentKey)
            return ExplorerScreenSnapshot(
                packageName = if (currentKey.startsWith("ext:")) {
                    currentKey.removePrefix("ext:")
                } else {
                    targetPackage
                },
                title = screen.title,
                nodes = screen.nodes,
            )
        }

        override fun click(nodeId: Int): Boolean {
            clickCount += 1
            val screen = graph.getValue(currentKey)
            val next = screen.edges[nodeId] ?: return false
            currentKey = next
            return true
        }

        override fun pressBack(): Boolean {
            backCount += 1
            if (currentKey.startsWith("ext:") || currentKey != "home") {
                currentKey = "home"
            }
            return true
        }

        override fun settle() = Unit
    }

    @Test
    fun discoversScreensAndTransitions_andBouncesExternal() {
        val homeNodes = listOf(
            ExplorerNode(id = 1, text = "Чаты", isClickable = true, packageName = "com.demo"),
            ExplorerNode(id = 2, text = "Настройки", isClickable = true, packageName = "com.demo"),
            ExplorerNode(id = 3, text = "Открыть сайт", isClickable = true, packageName = "com.demo"),
            ExplorerNode(id = 4, text = "Отправить", isClickable = true, packageName = "com.demo"),
        )
        val chatsNodes = listOf(
            ExplorerNode(id = 1, text = "Чаты", isClickable = true, packageName = "com.demo"),
            ExplorerNode(id = 5, text = "Поиск", isClickable = true, packageName = "com.demo"),
        )
        val settingsNodes = listOf(
            ExplorerNode(id = 2, text = "Настройки", isClickable = true, packageName = "com.demo"),
            ExplorerNode(id = 6, text = "Профиль", isClickable = true, packageName = "com.demo"),
        )
        val driver = FakeDriver(
            graph = mapOf(
                "home" to FakeDriver.Screen(
                    title = "Home",
                    nodes = homeNodes,
                    edges = mapOf(
                        1 to "chats",
                        2 to "settings",
                        3 to "ext:com.android.chrome",
                    ),
                ),
                "chats" to FakeDriver.Screen(title = "Chats", nodes = chatsNodes, edges = emptyMap()),
                "settings" to FakeDriver.Screen(title = "Settings", nodes = settingsNodes, edges = emptyMap()),
                "ext:com.android.chrome" to FakeDriver.Screen(
                    title = "Chrome",
                    nodes = emptyList(),
                    edges = emptyMap(),
                ),
            ),
            currentKey = "home",
            targetPackage = "com.demo",
        )
        val engine = AppExplorerEngine(
            driver = driver,
            config = ExplorerConfig(maxSteps = 20, timeoutMs = 10_000L, maxScreens = 10),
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
        // Mutating "Отправить" must never be clicked.
        assertTrue(draft.screens.none { screen ->
            screen.transitions.any { it.elementLabel.equals("Отправить", ignoreCase = true) }
        })
        assertTrue(
            draft.status == ExplorationStatus.COMPLETED ||
                draft.status == ExplorationStatus.PARTIAL,
        )
    }

    @Test
    fun respectsCancelDuringExplore() {
        val nodes = (1..8).map {
            ExplorerNode(id = it, text = "Tab$it", isClickable = true, packageName = "com.demo")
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
            config = ExplorerConfig(maxSteps = 30, timeoutMs = 10_000L),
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
        assertEquals(ExplorationStatus.PARTIAL, draft.status)
        assertEquals("test", draft.cancelReason)
    }

    @Test
    fun respectsStepLimit() {
        val nodes = (1..8).map {
            ExplorerNode(id = it, text = "Tab$it", isClickable = true, packageName = "com.demo")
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
            config = ExplorerConfig(maxSteps = 2, timeoutMs = 10_000L),
            clockMs = { 0L },
        ).explore("com.demo", "Demo", 1L, "1")
        assertTrue(draft.stepsTaken <= 4) // clicks + possible Back unwinds
        assertTrue(
            draft.status == ExplorationStatus.PARTIAL ||
                draft.status == ExplorationStatus.COMPLETED,
        )
    }

    @Test
    fun refusesSensitivePackage() {
        val driver = FakeDriver(
            graph = mapOf("home" to FakeDriver.Screen("Home", emptyList(), emptyMap())),
            currentKey = "home",
            targetPackage = "ru.sberbankmobile",
        )
        val draft = AppExplorerEngine(driver).explore(
            packageName = "ru.sberbankmobile",
            appLabel = "Sber",
            appVersionCode = 1L,
            appVersionName = "1",
        )
        assertEquals(ExplorationStatus.FAILED, draft.status)
        assertTrue(draft.screens.isEmpty())
    }
}
