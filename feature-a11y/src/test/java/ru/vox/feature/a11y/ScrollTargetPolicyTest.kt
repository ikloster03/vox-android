package ru.vox.feature.a11y

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollTargetPolicyTest {

    @Test
    fun xiaomiClockOriginalViewPagerIsNeverScrolled() {
        val pager = ScreenDistiller.DistilledNode(
            id = 1,
            cls = "OriginalViewPager",
            viewId = "viewpager",
            scrollable = true,
            canScrollForward = true,
            left = 0,
            top = 0,
            right = 1220,
            bottom = 2712,
        )
        assertNull(ScrollTargetPolicy.selectVerticalTarget(ScrollTargetPolicy.fromDistilled(listOf(pager))))
        val renamed = pager.copy(cls = "FrameLayout")
        assertNull(ScrollTargetPolicy.selectVerticalTarget(ScrollTargetPolicy.fromDistilled(listOf(renamed))))
    }

    @Test
    fun viewPagerContainingRecyclerViewSelectsRecyclerView() {
        val pager = ScrollTargetPolicy.Candidate(
            id = 1,
            cls = "ViewPager2",
            scrollable = true,
            left = 0,
            top = 200,
            right = 1080,
            bottom = 2200,
            actions = ScrollTargetPolicy.ScrollActions(left = true, right = true),
        )
        val list = ScrollTargetPolicy.Candidate(
            id = 2,
            cls = "RecyclerView",
            scrollable = true,
            left = 0,
            top = 360,
            right = 1080,
            bottom = 2000,
            collectionRows = 12,
            collectionCols = 1,
            actions = ScrollTargetPolicy.ScrollActions(down = true, up = true, forward = true),
        )
        val selection = ScrollTargetPolicy.selectVerticalTarget(listOf(pager, list))
        assertNotNull(selection)
        assertEquals(2, selection!!.id)
        assertEquals("RecyclerView", selection.cls)
        assertEquals(
            ScrollTargetPolicy.ScrollMethod.ACTION_DIRECTIONAL,
            selection.preferredMethod,
        )
    }

    @Test
    fun horizontalOnlyPagerIsRejected() {
        val pager = ScrollTargetPolicy.Candidate(
            id = 7,
            cls = "ViewPager",
            scrollable = true,
            left = 0,
            top = 0,
            right = 1080,
            bottom = 2400,
            collectionRows = 1,
            collectionCols = 4,
            actions = ScrollTargetPolicy.ScrollActions(left = true, right = true),
        )
        assertNull(ScrollTargetPolicy.selectVerticalTarget(listOf(pager)))
        assertTrue(ScrollTargetPolicy.isHorizontalPagerOrStrip(pager))
        assertFalse(ScrollTargetPolicy.isVerticallyScrollableCandidate(pager))
    }

    @Test
    fun directionalActionPreferredOverForward() {
        val list = ScrollTargetPolicy.Candidate(
            id = 3,
            cls = "RecyclerView",
            scrollable = true,
            left = 0,
            top = 100,
            right = 800,
            bottom = 1800,
            actions = ScrollTargetPolicy.ScrollActions(
                down = true,
                up = true,
                forward = true,
                backward = true,
            ),
        )
        assertEquals(
            ScrollTargetPolicy.ScrollMethod.ACTION_DIRECTIONAL,
            ScrollTargetPolicy.preferredMethod(list, ScrollTargetPolicy.Direction.DOWN),
        )
        assertEquals(
            listOf(
                ScrollTargetPolicy.ScrollMethod.ACTION_DIRECTIONAL,
                ScrollTargetPolicy.ScrollMethod.ACTION_FORWARD_BACKWARD,
                ScrollTargetPolicy.ScrollMethod.GESTURE,
            ),
            ScrollTargetPolicy.actionPreferenceOrder(ScrollTargetPolicy.Direction.DOWN),
        )
    }

    @Test
    fun innermostVerticalContainerWinsOverOuterScrollView() {
        val outer = ScrollTargetPolicy.Candidate(
            id = 1,
            cls = "ScrollView",
            scrollable = true,
            left = 0,
            top = 0,
            right = 1000,
            bottom = 2000,
            actions = ScrollTargetPolicy.ScrollActions(forward = true, backward = true),
        )
        val inner = ScrollTargetPolicy.Candidate(
            id = 2,
            cls = "RecyclerView",
            scrollable = true,
            left = 40,
            top = 200,
            right = 960,
            bottom = 1800,
            collectionRows = 8,
            collectionCols = 1,
            actions = ScrollTargetPolicy.ScrollActions(down = true, up = true),
        )
        val selection = ScrollTargetPolicy.selectVerticalTarget(listOf(outer, inner))
        assertEquals(2, selection?.id)
    }

    @Test
    fun verticalSwipeUsesEqualXAndFifteenPercentMargins() {
        val swipe = ScrollTargetPolicy.verticalSwipe(
            left = 0,
            top = 0,
            right = 1000,
            bottom = 1000,
            direction = ScrollTargetPolicy.Direction.DOWN,
        )
        assertNotNull(swipe)
        assertEquals(500f, swipe!!.startX, 0.01f)
        assertEquals(swipe.startX, swipe.endX, 0.01f)
        assertEquals(850f, swipe.startY, 0.01f)
        assertEquals(150f, swipe.endY, 0.01f)
    }

    @Test
    fun tabChangeEvaluationExcludesNode() {
        val before = ScrollTargetPolicy.TabFingerprint(
            selectedLabel = "Будильник",
            selectedNodeId = 10,
            selectedBoundsKey = "0,100,200,180",
            titleLabel = "Будильник",
        )
        val after = ScrollTargetPolicy.TabFingerprint(
            selectedLabel = "Секундомер",
            selectedNodeId = 12,
            selectedBoundsKey = "400,100,600,180",
            titleLabel = "Секундомер",
        )
        val outcome = ScrollTargetPolicy.evaluateAfterScroll(
            tabBefore = before,
            tabAfter = after,
            scrolledNodeId = 1,
            method = ScrollTargetPolicy.ScrollMethod.ACTION_FORWARD_BACKWARD,
            scrollOk = true,
        )
        assertFalse(outcome.success)
        assertTrue(outcome.tabChanged)
        assertEquals(1, outcome.excludeNodeId)
        assertEquals("scroll changed tab — reverted", outcome.message)
    }

    @Test
    fun scrollWithTabGuardRevertsAndTriesNextCandidate() = runBlocking {
        val bad = distilled(
            id = 5,
            cls = "FrameLayout",
            scrollable = true,
            left = 0,
            top = 300,
            right = 1080,
            bottom = 2100,
            canScrollForward = true,
            canScrollBackward = true,
        )
        val list = distilled(
            id = 2,
            cls = "RecyclerView",
            scrollable = true,
            left = 40,
            top = 400,
            right = 1040,
            bottom = 2000,
            collectionRows = 10,
            collectionCols = 1,
            canScrollDown = true,
            canScrollUp = true,
        )
        val alarmTab = distilled(
            id = 10,
            text = "Будильник",
            selected = true,
            left = 20,
            top = 120,
            right = 220,
            bottom = 200,
        )
        val worldTab = distilled(
            id = 11,
            text = "Мировое время",
            left = 240,
            top = 120,
            right = 520,
            bottom = 200,
        )

        var reads = 0
        var tabOnAlarm = true
        val scrolled = mutableListOf<Int>()
        val clicked = mutableListOf<Int>()
        val excluded = mutableSetOf<Int>()
        val logs = mutableListOf<String>()

        fun tabs(): List<ScreenDistiller.DistilledNode> =
            if (tabOnAlarm) {
                listOf(alarmTab.copy(selected = true), worldTab.copy(selected = null))
            } else {
                listOf(alarmTab.copy(selected = null), worldTab.copy(selected = true))
            }

        val result = ScrollTargetPolicy.scrollWithTabGuard(
            direction = ScrollTargetPolicy.Direction.DOWN,
            excludedIds = excluded,
            readNodes = {
                reads++
                // First attempt: only the bad vertical FrameLayout is visible as scrollable.
                // After it is excluded, the RecyclerView becomes available.
                val scrollables = if (5 in excluded) listOf(bad, list) else listOf(bad)
                tabs() + scrollables
            },
            scrollNode = { id, _ ->
                scrolled += id
                if (id == bad.id) {
                    tabOnAlarm = false
                    true to ScrollTargetPolicy.ScrollMethod.ACTION_FORWARD_BACKWARD
                } else {
                    tabOnAlarm = true
                    true to ScrollTargetPolicy.ScrollMethod.ACTION_DIRECTIONAL
                }
            },
            clickNode = { id ->
                clicked += id
                if (id == alarmTab.id) tabOnAlarm = true
                true
            },
            log = { logs += it },
        )

        assertTrue(result.ok)
        assertTrue(result.revertedTab)
        assertEquals(listOf(5, 2), scrolled)
        assertTrue(clicked.contains(10))
        assertTrue(excluded.contains(5))
        assertTrue(logs.any { it.contains("scroll changed tab — reverted") })
        assertTrue(reads >= 2)
    }

    @Test
    fun xiaomiClockAlarmTabFixtureSelectsAlarmRecyclerView() {
        val nodes = xiaomiClockAlarmTabFixture()
        val selection = ScrollTargetPolicy.selectVerticalTarget(
            ScrollTargetPolicy.fromDistilled(nodes),
        )
        assertNotNull(selection)
        assertEquals("RecyclerView", selection!!.cls)
        val finger = ScrollTargetPolicy.captureTabFingerprintFromDistilled(nodes)
        assertEquals("Будильник", finger?.selectedLabel)
        // Largest area would be ViewPager2 — ensure we did not pick it.
        val largestAreaId = nodes
            .filter { it.scrollable }
            .maxByOrNull { ScreenDistiller.visibleArea(it) }
            ?.id
        assertEquals(1, largestAreaId) // ViewPager2
        assertTrue(selection.id != largestAreaId)
    }

    @Test
    fun largestScrollableNodeIdUsesVerticalPolicy() {
        val nodes = xiaomiClockAlarmTabFixture()
        val id = ScreenDistiller.largestScrollableNodeId(nodes)
        assertEquals(2, id)
    }

    private fun distilled(
        id: Int,
        cls: String? = null,
        text: String? = null,
        scrollable: Boolean = false,
        selected: Boolean? = null,
        left: Int? = null,
        top: Int? = null,
        right: Int? = null,
        bottom: Int? = null,
        collectionRows: Int? = null,
        collectionCols: Int? = null,
        canScrollDown: Boolean? = null,
        canScrollUp: Boolean? = null,
        canScrollLeft: Boolean? = null,
        canScrollRight: Boolean? = null,
        canScrollForward: Boolean? = null,
        canScrollBackward: Boolean? = null,
    ) = ScreenDistiller.DistilledNode(
        id = id,
        cls = cls,
        text = text,
        scrollable = scrollable,
        selected = selected,
        left = left,
        top = top,
        right = right,
        bottom = bottom,
        collectionRows = collectionRows,
        collectionCols = collectionCols,
        canScrollDown = canScrollDown,
        canScrollUp = canScrollUp,
        canScrollLeft = canScrollLeft,
        canScrollRight = canScrollRight,
        canScrollForward = canScrollForward,
        canScrollBackward = canScrollBackward,
    )

    /**
     * Mimics Xiaomi / HyperOS Clock alarm tab: top tabs + ViewPager2 + alarm list.
     */
    private fun xiaomiClockAlarmTabFixture(): List<ScreenDistiller.DistilledNode> = listOf(
        distilled(
            id = 10,
            text = "Будильник",
            selected = true,
            left = 16,
            top = 140,
            right = 220,
            bottom = 220,
        ),
        distilled(
            id = 11,
            text = "Мировое время",
            left = 230,
            top = 140,
            right = 520,
            bottom = 220,
        ),
        distilled(
            id = 12,
            text = "Секундомер",
            left = 530,
            top = 140,
            right = 780,
            bottom = 220,
        ),
        distilled(
            id = 13,
            text = "Таймер",
            left = 790,
            top = 140,
            right = 980,
            bottom = 220,
        ),
        distilled(
            id = 1,
            cls = "ViewPager2",
            scrollable = true,
            left = 0,
            top = 230,
            right = 1080,
            bottom = 2300,
            collectionRows = 1,
            collectionCols = 4,
            canScrollLeft = true,
            canScrollRight = true,
        ),
        distilled(
            id = 2,
            cls = "RecyclerView",
            scrollable = true,
            left = 0,
            top = 360,
            right = 1080,
            bottom = 2100,
            collectionRows = 14,
            collectionCols = 1,
            canScrollDown = true,
            canScrollUp = true,
            canScrollForward = true,
            canScrollBackward = true,
        ),
        distilled(
            id = 20,
            text = "07:00",
            left = 48,
            top = 400,
            right = 280,
            bottom = 480,
        ),
        distilled(
            id = 21,
            text = "Включено",
            cls = "SlidingButton",
            selected = null,
            left = 900,
            top = 420,
            right = 1040,
            bottom = 500,
        ),
    )
}
