package ru.vox.feature.a11y

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NodeRematchPolicyTest {

    @Test
    fun contentDescriptionOnlyNode_matchesViaSpokenText() {
        // Distiller stores spokenText() (falls back to contentDescription) in `text`.
        val target = ScreenDistiller.DistilledNode(
            id = 12,
            text = "Записать голосовое сообщение",
            desc = "Записать голосовое сообщение",
            cls = "ImageView",
            clickable = true,
            left = 900,
            top = 2200,
            right = 1080,
            bottom = 2350,
        )
        assertTrue(
            NodeRematchPolicy.matches(
                liveSpoken = "Записать голосовое сообщение",
                liveContentDescription = "Записать голосовое сообщение",
                liveClassSimple = "ImageView",
                liveViewIdSimple = null,
                liveClickable = true,
                liveEditable = false,
                liveLeft = 900,
                liveTop = 2200,
                liveRight = 1080,
                liveBottom = 2350,
                target = target,
            ),
        )
        // Raw AccessibilityNodeInfo.text is null — must NOT be required.
        assertFalse(
            NodeRematchPolicy.labelsMatch(
                liveSpoken = null,
                liveContentDescription = "Записать голосовое сообщение",
                liveClassSimple = "ImageView",
                liveViewIdSimple = null,
                liveClickable = true,
                liveEditable = false,
                target = target,
            ),
        )
    }

    @Test
    fun micToSendLabelDrift_stillMatchesByBoundsAndRole() {
        val target = ScreenDistiller.DistilledNode(
            id = 12,
            text = "Записать голосовое сообщение",
            desc = "Записать голосовое сообщение",
            cls = "ImageView",
            clickable = true,
            left = 900,
            top = 2200,
            right = 1080,
            bottom = 2350,
        )
        assertTrue(
            NodeRematchPolicy.matches(
                liveSpoken = "Отправить",
                liveContentDescription = "Отправить",
                liveClassSimple = "ImageView",
                liveViewIdSimple = null,
                liveClickable = true,
                liveEditable = false,
                liveLeft = 902,
                liveTop = 2201,
                liveRight = 1078,
                liveBottom = 2348,
                target = target,
            ),
        )
    }

    @Test
    fun unrelatedNode_doesNotMatch() {
        val target = ScreenDistiller.DistilledNode(
            id = 3,
            text = "Мама",
            cls = "TextView",
            clickable = true,
            left = 40,
            top = 400,
            right = 400,
            bottom = 480,
        )
        assertFalse(
            NodeRematchPolicy.matches(
                liveSpoken = "Папа",
                liveContentDescription = null,
                liveClassSimple = "TextView",
                liveViewIdSimple = null,
                liveClickable = true,
                liveEditable = false,
                liveLeft = 40,
                liveTop = 900,
                liveRight = 400,
                liveBottom = 980,
                target = target,
            ),
        )
    }
}
