package ru.vox.feature.a11y.explorer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hardening scenarios: first snapshot relaunch, recovery SM, settle logging.
 */
class AppExplorerEngineHardenTest {

    private fun fastConfig(
        maxSteps: Int = 10,
        maxRecoveryAttempts: Int = 2,
        maxBackRecovery: Int = 3,
        firstSnapshotTimeoutMs: Long = 0L,
    ) = ExplorerConfig(
        maxSteps = maxSteps,
        timeoutMs = 10_000L,
        foregroundWaitMs = 0L,
        foregroundPollMs = 0L,
        firstSnapshotTimeoutMs = firstSnapshotTimeoutMs,
        firstSnapshotQuietMs = 0L,
        settleMinMs = 0L,
        settleMaxMs = 0L,
        settleQuietMs = 0L,
        maxRecoveryAttempts = maxRecoveryAttempts,
        maxBackRecovery = maxBackRecovery,
    )

    @Test
    fun firstSnapshot_emptyThenRelaunchSucceeds() {
        var phase = 0
        val homeNode = ExplorerNode(
            id = 1,
            text = "Alarm",
            isClickable = true,
            packageName = "com.android.deskclock",
            left = 10,
            top = 300,
            right = 100,
            bottom = 380,
        )
        val driver = object : ExplorerTreeDriver {
            var openAppCount = 0
            override fun currentSnapshot(): ExplorerScreenSnapshot {
                return if (phase == 0) {
                    ExplorerScreenSnapshot(
                        packageName = "com.android.deskclock",
                        title = "",
                        nodes = emptyList(),
                    )
                } else {
                    ExplorerScreenSnapshot(
                        packageName = "com.android.deskclock",
                        title = "Clock",
                        nodes = listOf(homeNode),
                        statusBarBottomPx = 80,
                    )
                }
            }

            override fun click(nodeId: Int) = true
            override fun pressBack() = true
            override fun settle() = Unit
            override fun openApp(packageName: String): Boolean {
                openAppCount += 1
                phase = 1
                return true
            }
        }

        // firstSnapshotTimeoutMs=0: first attempt fails (empty), relaunch fills nodes.
        val draft = AppExplorerEngine(
            driver = driver,
            config = fastConfig(firstSnapshotTimeoutMs = 0L),
            clockMs = { 0L },
        ).explore("com.android.deskclock", "Clock", 1L, "1")

        assertTrue(driver.openAppCount >= 1)
        assertTrue(draft.screens.isNotEmpty())
        assertTrue(draft.status != ExplorationStatus.FAILED || draft.screens.isNotEmpty())
    }

    @Test
    fun firstSnapshot_emptyAfterRelaunch_fails() {
        val driver = object : ExplorerTreeDriver {
            var openAppCount = 0
            override fun currentSnapshot(): ExplorerScreenSnapshot =
                ExplorerScreenSnapshot(
                    packageName = "com.android.deskclock",
                    nodes = emptyList(),
                )
            override fun click(nodeId: Int) = false
            override fun pressBack() = true
            override fun settle() = Unit
            override fun openApp(packageName: String): Boolean {
                openAppCount += 1
                return true
            }
        }
        val draft = AppExplorerEngine(
            driver = driver,
            config = fastConfig(),
            clockMs = { 0L },
        ).explore("com.android.deskclock", "Clock", 1L, "1")
        assertEquals(ExplorationStatus.FAILED, draft.status)
        assertEquals("empty_target_snapshot", draft.cancelReason)
        assertTrue(driver.openAppCount >= 1)
    }

    @Test
    fun recovery_backThenRelaunchThenLostApp() {
        var pkg = "com.demo"
        var openFailsLeft = 3
        val driver = object : ExplorerTreeDriver {
            var backCount = 0
            var openAppCount = 0
            override fun currentSnapshot(): ExplorerScreenSnapshot {
                val nodes = if (pkg == "com.demo") {
                    listOf(
                        ExplorerNode(
                            id = 1,
                            text = "Share",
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
                pkg = "com.android.chrome"
                return true
            }

            override fun pressBack(): Boolean {
                backCount += 1
                return true
            }

            override fun settle() = Unit

            override fun openApp(packageName: String): Boolean {
                openAppCount += 1
                openFailsLeft -= 1
                // Stay lost.
                pkg = "com.android.chrome"
                return false
            }
        }

        val draft = AppExplorerEngine(
            driver = driver,
            config = fastConfig(maxRecoveryAttempts = 2, maxBackRecovery = 3),
            clockMs = { 0L },
        ).explore("com.demo", "Demo", 1L, "1")

        assertEquals(ExplorationStatus.LOST_APP, draft.status)
        assertTrue(driver.backCount >= 1)
        assertTrue(driver.openAppCount >= 1)
        assertTrue(draft.recoveries >= 1)
        assertTrue(draft.externalExits.any { it.contains("Share", ignoreCase = true) })
    }

    @Test
    fun settleMs_loggedInProgress() {
        val messages = mutableListOf<String>()
        val node = ExplorerNode(
            id = 1,
            text = "Tab",
            isClickable = true,
            packageName = "com.demo",
            left = 10,
            top = 300,
            right = 100,
            bottom = 380,
        )
        val driver = object : ExplorerTreeDriver {
            override fun currentSnapshot() = ExplorerScreenSnapshot(
                packageName = "com.demo",
                title = "Home",
                nodes = listOf(node),
                statusBarBottomPx = 80,
            )
            override fun click(nodeId: Int) = true
            override fun pressBack() = true
            override fun settle() = Unit
            override fun openApp(packageName: String) = true
        }
        AppExplorerEngine(
            driver = driver,
            config = fastConfig(maxSteps = 3),
            clockMs = { 0L },
        ).explore("com.demo", "Demo", 1L, "1") { progress ->
            messages += progress.message
        }
        assertTrue(messages.any { it.startsWith("settleMs=") })
    }

    @Test
    fun nothingToExplore_splashWithoutActions() {
        val driver = object : ExplorerTreeDriver {
            override fun currentSnapshot() = ExplorerScreenSnapshot(
                packageName = "com.ottai.seas",
                title = "Ottai",
                nodes = listOf(
                    ExplorerNode(
                        id = 1,
                        text = "Splash",
                        packageName = "com.ottai.seas",
                        isClickable = false,
                    ),
                ),
            )
            override fun click(nodeId: Int) = false
            override fun pressBack() = true
            override fun settle() = Unit
            override fun openApp(packageName: String) = true
        }
        val draft = AppExplorerEngine(
            driver = driver,
            config = fastConfig(),
            clockMs = { 0L },
        ).explore("com.ottai.seas", "Ottai", 1L, "1")
        assertEquals(ExplorationStatus.NOTHING_TO_EXPLORE, draft.status)
        assertTrue(draft.stepsTaken <= 1)
    }
}
