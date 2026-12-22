package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NodeRematchPolicyFindBestMatchTest {

    @Test
    fun findBestMatch_prefersExactLabel() {
        val target = ScreenDistiller.DistilledNode(
            id = -1,
            text = "Отправить",
            desc = "Отправить",
            cls = "ImageView",
            clickable = true,
            left = 900,
            top = 2200,
            right = 1080,
            bottom = 2350,
        )
        val live = listOf(
            ScreenDistiller.DistilledNode(
                id = 1,
                text = "Микрофон",
                cls = "ImageView",
                clickable = true,
                left = 100,
                top = 2200,
                right = 200,
                bottom = 2350,
            ),
            ScreenDistiller.DistilledNode(
                id = 2,
                text = "Отправить",
                desc = "Отправить",
                cls = "ImageView",
                clickable = true,
                left = 900,
                top = 2200,
                right = 1080,
                bottom = 2350,
            ),
        )
        assertEquals(2, NodeRematchPolicy.findBestMatch(live, target)?.id)
    }

    @Test
    fun findBestMatch_returnsNullWhenNothingFits() {
        val target = ScreenDistiller.DistilledNode(
            id = -1,
            text = "Мама",
            cls = "TextView",
            clickable = true,
            left = 10,
            top = 10,
            right = 100,
            bottom = 40,
        )
        val live = listOf(
            ScreenDistiller.DistilledNode(
                id = 3,
                text = "Папа",
                cls = "TextView",
                clickable = true,
                left = 10,
                top = 200,
                right = 100,
                bottom = 240,
            ),
        )
        assertNull(NodeRematchPolicy.findBestMatch(live, target))
    }
}
