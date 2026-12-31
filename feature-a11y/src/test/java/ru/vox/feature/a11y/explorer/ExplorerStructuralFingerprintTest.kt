package ru.vox.feature.a11y.explorer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ottai-like CGM fixture: glucose value + chart churn must not change
 * structural fingerprint used for settle / stall / progress.
 */
class ExplorerStructuralFingerprintTest {

    @Test
    fun ottaiLike_glucoseAndChartChurn_sameStructuralFingerprint() {
        val base = ottaiSnapshot(glucose = "6.2", chartSeed = 1)
        val churned = ottaiSnapshot(glucose = "6.8", chartSeed = 2)
        val fp1 = ExplorerStructuralFingerprint.of(base)
        val fp2 = ExplorerStructuralFingerprint.of(churned)
        assertEquals(fp1, fp2)
        assertEquals(
            AppExplorerEngine.screenSignature(base),
            AppExplorerEngine.screenSignature(churned),
        )
    }

    @Test
    fun structural_changesWhenTabAppears() {
        val a = ottaiSnapshot(glucose = "6.2", chartSeed = 1)
        val b = ottaiSnapshot(glucose = "6.2", chartSeed = 1).copy(
            nodes = a.nodes + ExplorerNode(
                id = 99,
                text = "History",
                className = "android.widget.TextView",
                viewIdResourceName = "com.ottai.seas:id/tab_history",
                isClickable = true,
                packageName = PKG,
            ),
        )
        assertNotEquals(
            ExplorerStructuralFingerprint.of(a),
            ExplorerStructuralFingerprint.of(b),
        )
    }

    @Test
    fun volatileText_andProgressAndLiveRegion_detected() {
        assertTrue(ExplorerStructuralFingerprint.isVolatileText("6.2"))
        assertTrue(ExplorerStructuralFingerprint.isVolatileText("112 mg/dL"))
        assertTrue(ExplorerStructuralFingerprint.isVolatileText("12:34"))
        assertFalse(ExplorerStructuralFingerprint.isVolatileText("Settings"))

        val progress = ExplorerNode(
            id = 1,
            className = "android.widget.ProgressBar",
            packageName = PKG,
        )
        assertTrue(ExplorerStructuralFingerprint.isProgressBar(progress))
        assertTrue(ExplorerStructuralFingerprint.isVolatileNode(progress))

        val live = ExplorerNode(
            id = 2,
            text = "updating…",
            isLiveRegion = true,
            packageName = PKG,
        )
        assertTrue(ExplorerStructuralFingerprint.isVolatileNode(live))

        val chart = ExplorerNode(
            id = 3,
            className = "android.view.View",
            viewIdResourceName = "com.ottai.seas:id/glucose_chart",
            packageName = PKG,
        )
        assertTrue(ExplorerStructuralFingerprint.isChartOrGraph(chart))
        assertTrue(ExplorerStructuralFingerprint.isVolatileNode(chart))
    }

    @Test
    fun settle_capsOutOnVolatileChurn_viaStructuralFingerprint() {
        var now = 0L
        var glucose = 6.0
        val result = ExplorerUiSettle.waitUntilSettled(
            minMs = 50L,
            maxMs = 400L,
            quietMs = 200L,
            pollMs = 50L,
            readFingerprint = {
                glucose += 0.1
                ExplorerStructuralFingerprint.of(ottaiSnapshot("%.1f".format(glucose), 1))
            },
            sleepMs = { ms -> now += ms },
            nowMs = { now },
        )
        // Structural fingerprint is stable → settles within quiet window, not forever.
        assertTrue(result.settled)
        assertTrue(result.elapsedMs <= 400L)
        assertTrue(result.elapsedMs >= 50L)
    }

    private fun ottaiSnapshot(glucose: String, chartSeed: Int): ExplorerScreenSnapshot {
        return ExplorerScreenSnapshot(
            packageName = PKG,
            title = "Glucose $glucose",
            nodes = listOf(
                ExplorerNode(
                    id = 1,
                    text = glucose,
                    className = "android.widget.TextView",
                    packageName = PKG,
                    left = 100,
                    top = 200,
                    right = 200,
                    bottom = 280,
                ),
                ExplorerNode(
                    id = 2,
                    text = "mmol/L",
                    className = "android.widget.TextView",
                    viewIdResourceName = "com.ottai.seas:id/unit",
                    packageName = PKG,
                ),
                ExplorerNode(
                    id = 3,
                    text = "chart-$chartSeed",
                    className = "android.view.View",
                    viewIdResourceName = "com.ottai.seas:id/glucose_chart",
                    packageName = PKG,
                    left = 0,
                    top = 300,
                    right = 1080,
                    bottom = 800,
                ),
                ExplorerNode(
                    id = 4,
                    text = "12:3$chartSeed",
                    className = "android.widget.TextView",
                    isLiveRegion = true,
                    packageName = PKG,
                ),
                ExplorerNode(
                    id = 5,
                    className = "android.widget.ProgressBar",
                    viewIdResourceName = "com.ottai.seas:id/sync_progress",
                    packageName = PKG,
                ),
                ExplorerNode(
                    id = 6,
                    text = "Settings",
                    className = "android.widget.ImageButton",
                    viewIdResourceName = "com.ottai.seas:id/settings",
                    isClickable = true,
                    packageName = PKG,
                    left = 900,
                    top = 80,
                    right = 1000,
                    bottom = 180,
                ),
            ),
        )
    }

    companion object {
        private const val PKG = "com.ottai.seas"
    }
}
