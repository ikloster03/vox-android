package ru.vox.feature.a11y

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.feature.a11y.ScrollTargetPolicy.Bounds
import ru.vox.feature.a11y.ScrollTargetPolicy.Candidate
import ru.vox.feature.a11y.ScrollTargetPolicy.Direction
import ru.vox.feature.a11y.ScrollTargetPolicy.ScrollActions
import ru.vox.feature.a11y.ScrollTargetPolicy.ScrollMethod

class ScrollTargetPolicyTest {

    private fun box(
        id: Int,
        cls: String?,
        b: Bounds,
        actions: ScrollActions = ScrollActions(),
        rows: Int? = null,
        cols: Int? = null,
        pagerChild: Boolean = false,
    ) = Candidate(
        id = id,
        cls = cls,
        scrollable = true,
        left = b.left,
        top = b.top,
        right = b.right,
        bottom = b.bottom,
        collectionRows = rows,
        collectionCols = cols,
        pagerChild = pagerChild,
        actions = actions,
    )

    @Test
    fun viewPagerContainingRecyclerViewSelectsRecyclerView() {
        val pager = box(1, "ViewPager", Bounds(0, 200, 1080, 2200), ScrollActions(forward = true))
        val list = box(
            2, "RecyclerView", Bounds(0, 360, 1080, 2000),
            ScrollActions(down = true, forward = true), rows = 12, cols = 1,
        )
        val selection = ScrollTargetPolicy.selectVerticalTarget(listOf(pager, list))
        assertEquals(2, selection?.id)
        assertEquals(ScrollMethod.ACTION_DIRECTIONAL, selection?.preferredMethod)
    }

    @Test
    fun viewPager2InternalRecyclerViewIsRejected() {
        val pagerList = box(
            1, "RecyclerView", Bounds(0, 0, 1080, 2200),
            ScrollActions(right = true, forward = true), rows = 1, cols = 4,
        )
        assertNull(ScrollTargetPolicy.selectVerticalTarget(listOf(pagerList)))
        val bare = box(3, "RecyclerView", Bounds(0, 0, 1080, 2200), ScrollActions(forward = true), pagerChild = true)
        assertNull(ScrollTargetPolicy.selectVerticalTarget(listOf(bare)))
    }

    @Test
    fun horizontalOnlyPagerIsRejected() {
        val pager = box(7, "ViewPager", Bounds(0, 0, 1080, 2400), ScrollActions(left = true, right = true))
        assertNull(ScrollTargetPolicy.selectVerticalTarget(listOf(pager)))
        val strip = box(8, "HorizontalScrollView", Bounds(0, 0, 1080, 150), ScrollActions(forward = true))
        assertNull(ScrollTargetPolicy.selectVerticalTarget(listOf(strip)))
        val columns = box(9, "FrameLayout", Bounds(0, 0, 1080, 2000), rows = 1, cols = 4)
        assertNull(ScrollTargetPolicy.selectVerticalTarget(listOf(columns)))
    }

    @Test
    fun directionalActionPreferredOverForward() {
        val both = ScrollActions(down = true, up = true, forward = true, backward = true)
        assertEquals(ScrollMethod.ACTION_DIRECTIONAL, ScrollTargetPolicy.preferredMethod(both, Direction.DOWN))
        assertEquals(ScrollMethod.ACTION_DIRECTIONAL, ScrollTargetPolicy.preferredMethod(both, Direction.UP))
        assertEquals(
            ScrollMethod.ACTION_FORWARD_BACKWARD,
            ScrollTargetPolicy.preferredMethod(ScrollActions(forward = true), Direction.DOWN),
        )
        assertEquals(ScrollMethod.GESTURE, ScrollTargetPolicy.preferredMethod(ScrollActions(), Direction.DOWN))
    }

    @Test
    fun endOfListIsDetected() {
        assertTrue(ScrollTargetPolicy.isAtEnd(ScrollActions(up = true, backward = true), Direction.DOWN))
        assertFalse(ScrollTargetPolicy.isAtEnd(ScrollActions(down = true), Direction.DOWN))
        assertFalse(ScrollTargetPolicy.isAtEnd(ScrollActions(), Direction.DOWN))
    }

    @Test
    fun innermostVerticalContainerWinsOverOuterScrollView() {
        val outer = box(1, "ScrollView", Bounds(0, 0, 1000, 2000), ScrollActions(forward = true))
        val inner = box(2, "RecyclerView", Bounds(40, 200, 960, 1800), ScrollActions(down = true), rows = 8, cols = 1)
        assertEquals(2, ScrollTargetPolicy.selectVerticalTarget(listOf(outer, inner))?.id)
    }

    @Test
    fun tinyNestedScrollableDoesNotStealMainList() {
        val list = box(1, "RecyclerView", Bounds(0, 0, 1000, 2000), ScrollActions(down = true), rows = 20, cols = 1)
        val tiny = box(2, "ScrollView", Bounds(10, 10, 200, 200), ScrollActions(down = true))
        assertEquals(1, ScrollTargetPolicy.selectVerticalTarget(listOf(list, tiny))?.id)
    }

    @Test
    fun explicitPagerTargetIsRedirectedToInnerList() {
        val pager = box(1, "ViewPager", Bounds(0, 200, 1080, 2200), ScrollActions(forward = true))
        val list = box(2, "RecyclerView", Bounds(0, 360, 1080, 2000), ScrollActions(down = true), rows = 12, cols = 1)
        assertEquals(2, ScrollTargetPolicy.selectVerticalTarget(listOf(pager, list), preferredId = 1)?.id)
    }

    @Test
    fun verticalSwipeUsesEqualXAndFifteenPercentMargins() {
        val swipe = ScrollTargetPolicy.verticalSwipe(Bounds(0, 0, 1000, 1000), Direction.DOWN)!!
        assertEquals(500f, swipe.startX, 0.01f)
        assertEquals(swipe.startX, swipe.endX, 0.01f)
        assertEquals(850f, swipe.startY, 0.01f)
        assertEquals(150f, swipe.endY, 0.01f)
    }

    @Test
    fun verticalSwipeAvoidsTabStripAndRejectsTinyBounds() {
        val swipe = ScrollTargetPolicy.verticalSwipe(
            Bounds(0, 0, 1000, 2000), Direction.DOWN, avoid = Bounds(0, 1800, 1000, 2000),
        )!!
        assertTrue(swipe.startY < 1800f)
        assertNull(ScrollTargetPolicy.verticalSwipe(Bounds(0, 0, 1, 1), Direction.DOWN))
        assertNull(ScrollTargetPolicy.verticalSwipe(Bounds(0, 0, 0, 0), Direction.UP))
    }

    @Test
    fun xiaomiClockAlarmTabFixtureSelectsAlarmRecyclerView() {
        val nodes = XiaomiClockFixture.alarmTab()
        val selection = ScrollTargetPolicy.selectVerticalTarget(ScrollTargetPolicy.fromDistilled(nodes))
        assertNotNull(selection)
        assertEquals(XiaomiClockFixture.LIST_ID, selection!!.id)
        assertEquals("RecyclerView", selection.cls)
        assertEquals(ScrollMethod.ACTION_DIRECTIONAL, selection.preferredMethod)
        assertEquals("Будильник", ScrollTargetPolicy.captureTabFingerprintFromDistilled(nodes)?.label)
        val largest = nodes.filter { it.scrollable }.maxBy { ScreenDistiller.visibleArea(it) }
        assertEquals(XiaomiClockFixture.PAGER_ID, largest.id)
    }

    @Test
    fun scrollingAlarmListDoesNotLookLikeTabChange() {
        val before = ScrollTargetPolicy.captureTabFingerprintFromDistilled(XiaomiClockFixture.alarmTab())
        val after = ScrollTargetPolicy.captureTabFingerprintFromDistilled(XiaomiClockFixture.alarmTab(scrollOffset = 400))
        assertFalse(ScrollTargetPolicy.tabChanged(before, after))
        val noTabs = XiaomiClockFixture.alarmTab().filter { it.id !in 10..13 && it.id != XiaomiClockFixture.PAGER_ID }
        assertNull(ScrollTargetPolicy.captureTabFingerprintFromDistilled(noTabs))
    }

    @Test
    fun scrollWithTabGuardRevertsAndTriesNextCandidate() = runBlocking {
        val bad = XiaomiClockFixture.node(5, "FrameLayout", Bounds(0, 300, 1080, 2100), scrollable = true, forward = true)
        val good = XiaomiClockFixture.node(6, "FrameLayout", Bounds(0, 300, 1000, 1800), scrollable = true, forward = true)
        var alarmSelected = true
        val scrolled = mutableListOf<Int>()
        val clicked = mutableListOf<Int>()
        val logs = mutableListOf<String>()
        val memory = ScrollTargetPolicy.ExclusionMemory()

        val result = ScrollTargetPolicy.scrollWithTabGuard(
            direction = Direction.DOWN,
            preferredId = bad.id,
            memory = memory,
            readNodes = { XiaomiClockFixture.tabs(alarmSelected) + listOf(bad, good) },
            scrollNode = { id, _ ->
                scrolled += id
                if (id == bad.id) alarmSelected = false
                true to ScrollMethod.ACTION_FORWARD_BACKWARD
            },
            clickNode = { id ->
                clicked += id
                alarmSelected = id == 10
                true
            },
            log = { logs += it },
        )

        assertTrue(result.ok)
        assertTrue(result.revertedTab)
        assertEquals(listOf(5, 6), scrolled)
        assertEquals(listOf(10), clicked)
        assertTrue(ScrollTargetPolicy.REVERTED_LOG in logs)
    }

    @Test
    fun scrollWithTabGuardRetryIsBounded() = runBlocking {
        val a = XiaomiClockFixture.node(5, "FrameLayout", Bounds(0, 300, 1080, 2100), scrollable = true, forward = true)
        val b = XiaomiClockFixture.node(6, "FrameLayout", Bounds(0, 300, 1000, 1800), scrollable = true, forward = true)
        val c = XiaomiClockFixture.node(7, "FrameLayout", Bounds(0, 300, 900, 1500), scrollable = true, forward = true)
        var alarmSelected = true
        var scrolls = 0
        val result = ScrollTargetPolicy.scrollWithTabGuard(
            direction = Direction.DOWN,
            readNodes = { XiaomiClockFixture.tabs(alarmSelected) + listOf(a, b, c) },
            scrollNode = { _, _ ->
                scrolls++
                alarmSelected = false
                true to ScrollMethod.ACTION_FORWARD_BACKWARD
            },
            clickNode = { alarmSelected = true; true },
        )
        assertFalse(result.ok)
        assertEquals(2, scrolls)
    }
}

/** Mimics the Xiaomi / HyperOS Clock alarm tab: bottom tabs, ViewPager2, alarm list. */
object XiaomiClockFixture {
    const val PAGER_ID = 1
    const val LIST_ID = 2
    private const val PKG = "com.android.deskclock"

    fun node(
        id: Int,
        cls: String?,
        b: Bounds,
        text: String? = null,
        clickable: Boolean = false,
        scrollable: Boolean = false,
        selected: Boolean = false,
        checked: Boolean? = null,
        rows: Int? = null,
        cols: Int? = null,
        down: Boolean = false,
        right: Boolean = false,
        forward: Boolean = false,
        pagerChild: Boolean = false,
        viewId: String? = null,
    ) = ScreenDistiller.DistilledNode(
        id = id,
        cls = cls,
        text = text,
        viewId = viewId,
        clickable = clickable,
        scrollable = scrollable,
        selected = selected.takeIf { it },
        checked = checked,
        packageName = PKG,
        left = b.left,
        top = b.top,
        right = b.right,
        bottom = b.bottom,
        collectionRows = rows,
        collectionCols = cols,
        canScrollDown = down.takeIf { it },
        canScrollRight = right.takeIf { it },
        canScrollForward = forward.takeIf { it },
        pagerChild = pagerChild,
    )

    fun tabs(alarmSelected: Boolean = true): List<ScreenDistiller.DistilledNode> =
        listOf("Будильник", "Часы", "Секундомер", "Таймер").mapIndexed { i, label ->
            node(
                id = 10 + i,
                cls = "TextView",
                b = Bounds(i * 270, 2300, i * 270 + 270, 2440),
                text = label,
                clickable = true,
                selected = if (alarmSelected) i == 0 else i == 1,
            )
        }

    fun alarmTab(scrollOffset: Int = 0): List<ScreenDistiller.DistilledNode> {
        val rows = (0 until 6).flatMap { i ->
            val top = 500 + i * 260 - scrollOffset
            if (top < 400) return@flatMap emptyList()
            listOf(
                node(20 + i * 2, "TextView", Bounds(48, top, 400, top + 100), text = "0${i + 1}:00"),
                node(
                    21 + i * 2, "SlidingButton", Bounds(900, top + 20, 1040, top + 100),
                    text = "Включено", clickable = true, checked = true,
                ),
            )
        }
        return listOf(
            node(3, "TextView", Bounds(48, 160, 600, 280), text = "Будильник"),
            node(
                PAGER_ID, "RecyclerView", Bounds(0, 0, 1080, 2300), scrollable = true,
                rows = 1, cols = 4, right = true, forward = true, pagerChild = true,
            ),
            node(
                LIST_ID, "RecyclerView", Bounds(0, 400, 1080, 2280), scrollable = true,
                rows = 14, cols = 1, down = true, forward = true, viewId = "alarm_list",
            ),
        ) + rows + tabs()
    }
}
