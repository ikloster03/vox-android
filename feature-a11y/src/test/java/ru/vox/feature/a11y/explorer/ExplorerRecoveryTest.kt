package ru.vox.feature.a11y.explorer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.feature.a11y.explorer.ExplorerForegroundPolicy.ExternalKind
import ru.vox.feature.a11y.explorer.ExplorerForegroundPolicy.Foreground
import ru.vox.feature.a11y.explorer.ExplorerForegroundPolicy.Window
import ru.vox.feature.a11y.explorer.ExplorerRecovery.Outcome

class ExplorerRecoveryTest {

    private var pkg: String? = "com.demo"
    private val actions = mutableListOf<String>()
    private val logs = mutableListOf<String>()

    private fun recovery(
        budget: Int = 3,
        onBack: () -> Unit = {},
        onRelaunch: () -> Boolean = { false },
    ) = ExplorerRecovery(
        targetPackage = "com.demo",
        maxBacks = 2,
        maxRelaunches = 1,
        budget = budget,
        readSnapshot = { ExplorerScreenSnapshot(packageName = pkg, nodes = emptyList()) },
        pressBack = {
            actions += "back"
            onBack()
        },
        relaunch = {
            actions += "relaunch"
            onRelaunch()
        },
        settle = {},
        log = { logs += it },
    )

    @Test
    fun backRestoresTarget() {
        pkg = "com.android.chrome"
        val r = recovery(onBack = { pkg = "com.demo" })
        assertEquals(Outcome.RECOVERED_BY_BACK, r.recover())
        assertEquals(listOf("back"), actions)
        assertTrue(logs.any { it.contains("used=1/3") })
    }

    @Test
    fun backThenRelaunchThenLost() {
        pkg = "com.android.chrome"
        val r = recovery()
        assertEquals(Outcome.LOST, r.recover())
        assertEquals(listOf("back", "back", "relaunch"), actions)
    }

    @Test
    fun successfulRelaunches_doNotEndExplorationEarly() {
        val r = recovery(budget = 3, onRelaunch = { pkg = "com.demo"; true })
        repeat(3) {
            pkg = "com.miui.home"
            assertEquals(Outcome.RECOVERED_BY_RELAUNCH, r.recover())
        }
        assertTrue(actions.all { it == "relaunch" })
        pkg = "com.miui.home"
        assertEquals(Outcome.LOST, r.recover())
        assertEquals(0, r.remaining)
    }

    @Test
    fun overlayIsNeverSentBack() {
        pkg = "com.android.systemui"
        val r = recovery(onRelaunch = { pkg = "com.demo"; true })
        assertEquals(Outcome.RECOVERED_BY_RELAUNCH, r.recover())
        assertEquals(listOf("relaunch"), actions)
    }

    @Test
    fun foregroundClassification() {
        fun f(p: String?) = ExplorerForegroundPolicy.classify(p, "com.demo")
        assertEquals(Foreground.TARGET, f("com.demo"))
        assertEquals(Foreground.IGNORED_OVERLAY, f("com.android.systemui"))
        assertEquals(Foreground.IGNORED_OVERLAY, f("com.google.android.inputmethod.latin"))
        assertEquals(Foreground.IGNORED_OVERLAY, f("ru.vox.assistant"))
        assertEquals(Foreground.IGNORED_OVERLAY, f(null))
        assertEquals(Foreground.FOREIGN, f("com.android.intentresolver"))
        assertEquals(ExternalKind.SHARE_SHEET, ExplorerForegroundPolicy.externalKind("com.android.intentresolver"))
        assertEquals(
            ExternalKind.PERMISSION_DIALOG,
            ExplorerForegroundPolicy.externalKind("com.google.android.permissioncontroller"),
        )
        assertEquals(ExternalKind.BROWSER, ExplorerForegroundPolicy.externalKind("com.yandex.browser"))
    }

    @Test
    fun coveringPermissionDialog_isDetected() {
        val target = Window("com.demo", type = 1, layer = 1, focused = false)
        val dialog = Window("com.google.android.permissioncontroller", 1, 2, true)
        val ime = Window("com.google.android.inputmethod.latin", 2, 3, true)
        val pip = Window("com.google.android.youtube", 1, 4, false)
        assertEquals(dialog, ExplorerForegroundPolicy.coveringWindow(listOf(target, dialog), "com.demo"))
        assertNull(ExplorerForegroundPolicy.coveringWindow(listOf(target, ime, pip), "com.demo"))
    }
}
