package ru.vox.assistant.data.mediacleanup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.mediacleanup.profile.HyperOsRecentsStrategy
import ru.vox.assistant.data.mediacleanup.profile.GenericRecentsStrategy
import ru.vox.assistant.data.scenarios.profile.ScenarioStrategyTier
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
    fun hyperOsStrategy_matchesLabelAlias() {
        val snap = F.snapshot(listOf(F.VLC))
        val strategy = HyperOsRecentsStrategy(ScenarioStrategyTier.OEM_VERIFIED)
        val card = strategy.findCard(snap, F.VLC, "VLC for Android")!!
        assertEquals("task_view_wrapper", card.root.viewId)
    }

    private fun withLabel(snap: ru.vox.feature.a11y.RecentsSnapshot, from: String, to: String) =
        snap.copy(nodes = snap.nodes.map { n ->
            n.copy(text = n.text?.replace(from, to), desc = n.desc?.replace(from, to))
        })

    @Test
    fun hyperOsStrategy_matchesReportedApps() {
        val strategy = HyperOsRecentsStrategy(ScenarioStrategyTier.OEM_VERIFIED)
        val base = F.snapshot(listOf(F.VOX, F.CLOCK))
        val cases = listOf(
            Triple("com.android.contacts", "Контакты", "Телефон"),
            Triple("com.android.contacts", "Контакты", "People"),
            Triple("com.google.android.gm", "Gmail", "Почта"),
            Triple("com.google.android.gm", "Gmail", "Inbox"),
            Triple("ru.yandex.music", "Яндекс Музыка", "музыка"),
            Triple("ru.yandex.yandexmaps", "Яндекс Карты", "Карты"),
            Triple("com.example.reader", "Читалка", "Читалка Pro"),
        )
        for ((pkg, label, shown) in cases) {
            val snap = withLabel(base, "Часы", shown)
            assertNotNull(pkg, strategy.findCard(snap, pkg, label))
            assertNull(pkg, GenericRecentsStrategy().findCard(snap, pkg, label).takeIf { !label.equals(shown, true) })
        }
        val music = withLabel(base, "Часы", "Музыка")
        assertNull(strategy.findCard(music, "ru.yandex.music", "Яндекс Музыка", setOf("Музыка")))
    }

    @Test
    fun voxAndClearAll_areProtected() {
        assertTrue(RecentsDismissPolicy.isVoxPackage(F.VOX, F.VOX))
        assertFalse(RecentsDismissPolicy.isVoxPackage(F.VLC, F.VOX))
        val clear = F.snapshot(apps).nodes.last()
        assertTrue(RecentsDismissPolicy.isClearAll(clear))
    }
}
