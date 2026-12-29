package ru.vox.assistant.data.mediacleanup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentsDismissPolicyTest {

    @Test
    fun matchesOnlyTargetPackage_notClearAllOrVox() {
        val nodes = HyperOsRecentsFixtures.twoAppRecents() +
            HyperOsRecentsFixtures.card(10, HyperOsRecentsFixtures.VOX, "Vox", top = 1400)
        val vlc = RecentsDismissPolicy.cardNodes(nodes, HyperOsRecentsFixtures.VLC, "VLC")
        assertTrue(vlc.any { it.packageName == HyperOsRecentsFixtures.VLC })
        assertFalse(vlc.any { RecentsDismissPolicy.isClearAll(it) })
        assertTrue(RecentsDismissPolicy.isVoxPackage(HyperOsRecentsFixtures.VOX, HyperOsRecentsFixtures.VOX))
        assertTrue(RecentsDismissPolicy.isClearAll(HyperOsRecentsFixtures.clearAll()))
    }

    @Test
    fun findDismissControl_nearCard() {
        val nodes = HyperOsRecentsFixtures.twoAppRecents()
        val card = RecentsDismissPolicy.cardNodes(nodes, HyperOsRecentsFixtures.VLC).first()
        val dismiss = RecentsDismissPolicy.findDismissControl(nodes, card)
        assertEquals("Закрыть", dismiss?.desc)
        assertFalse(RecentsDismissPolicy.isClearAll(dismiss!!))
    }

    @Test
    fun cardStillPresent_afterPartialDismiss() {
        val nodes = HyperOsRecentsFixtures.twoAppRecents()
        assertTrue(RecentsDismissPolicy.cardStillPresent(nodes, HyperOsRecentsFixtures.YOUTUBE))
        val withoutVlc = nodes.filterNot { it.packageName == HyperOsRecentsFixtures.VLC }
        assertFalse(RecentsDismissPolicy.cardStillPresent(withoutVlc, HyperOsRecentsFixtures.VLC, "VLC"))
        assertTrue(RecentsDismissPolicy.cardStillPresent(withoutVlc, HyperOsRecentsFixtures.YOUTUBE, "YouTube"))
    }
}
