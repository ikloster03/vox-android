package ru.vox.assistant.data.mediacleanup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.mediacleanup.HyperOsRecentsFixtures as F

class RecentsDismissPolicyTest {

    private val apps = listOf(F.VOX, F.VLC, F.YOUTUBE, F.CLOCK)

    @Test
    fun findsHyperOsCardByLabel_whenNodesBelongToLauncher() {
        val snap = F.snapshot(apps)
        assertTrue(RecentsDismissPolicy.isOverview(snap))
        val card = RecentsDismissPolicy.findCard(snap, F.CLOCK, "Часы")!!
        assertEquals("task_view_wrapper", card.root.viewId)
        assertTrue(card.members.none { it.text == "VLC" || RecentsDismissPolicy.isClearAll(it) })
        assertNull(RecentsDismissPolicy.findCard(snap, "com.google.android.gm", "Gmail"))
    }

    @Test
    fun homeScreen_isNotOverview() {
        assertFalse(RecentsDismissPolicy.isOverview(F.homeScreen()))
        assertNull(RecentsDismissPolicy.findCard(F.homeScreen(), F.VLC, "VLC"))
    }

    @Test
    fun dismissActionAndCloseButton_stayInsideCard() {
        val action = F.snapshot(apps, F.Dismiss.ACTION)
        val card = RecentsDismissPolicy.findCard(action, F.VLC, "VLC")!!
        val (node, a) = RecentsDismissPolicy.dismissAction(card)!!
        assertEquals(card.root.id, node.id)
        assertEquals(F.DISMISS_ACTION, a.id)

        val buttons = F.snapshot(apps, F.Dismiss.CLOSE_BUTTON)
        val yt = RecentsDismissPolicy.findCard(buttons, F.YOUTUBE, "YouTube")!!
        val close = RecentsDismissPolicy.closeButton(yt)
        assertNotNull(close)
        assertTrue(close!!.centerX in yt.root.left until yt.root.right)
        assertTrue(close.centerY in yt.root.top until yt.root.bottom)

        val plain = RecentsDismissPolicy.findCard(F.snapshot(apps), F.VLC, "VLC")!!
        assertNull(RecentsDismissPolicy.closeButton(plain))
    }

    @Test
    fun hyperOsGrid_swipesSidewaysOffScreen() {
        val snap = F.snapshot(apps)
        val card = RecentsDismissPolicy.findCard(snap, F.VLC, "VLC")!!
        val swipe = RecentsDismissPolicy.swipes(card, snap).first()
        assertEquals(swipe.startY, swipe.endY)
        assertTrue(swipe.endX > card.root.right)
    }

    @Test
    fun voxAndClearAll_areProtected() {
        assertTrue(RecentsDismissPolicy.isVoxPackage(F.VOX, F.VOX))
        assertFalse(RecentsDismissPolicy.isVoxPackage(F.VLC, F.VOX))
        val clear = F.snapshot(apps).nodes.last()
        assertTrue(RecentsDismissPolicy.isClearAll(clear))
    }
}
