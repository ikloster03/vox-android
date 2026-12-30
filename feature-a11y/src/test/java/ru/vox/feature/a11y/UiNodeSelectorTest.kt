package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiNodeSelectorTest {

    private fun node(
        id: Int,
        text: String? = null,
        desc: String? = null,
        viewId: String? = null,
        cls: String? = null,
        clickable: Boolean = false,
    ) = ScreenDistiller.DistilledNode(
        id = id,
        text = text,
        desc = desc,
        viewId = viewId,
        cls = cls,
        clickable = clickable,
    )

    private val nodes = listOf(
        node(1, text = "Send", clickable = true, viewId = "send_btn", cls = "Button"),
        node(2, text = "Alarm 16:30", clickable = false, viewId = "com.app:id/alarm_row"),
        node(3, text = "Alarm 12:00", clickable = true, viewId = "alarm_row"),
        node(4, text = "Label", desc = "Close dialog", clickable = true, cls = "android.widget.ImageButton"),
        node(5, text = "send", clickable = false),
    )

    @Test
    fun exactText_caseInsensitive() {
        val sel = UiNodeSelector(text = "SEND")
        val match = UiNodeSelectorMatcher.find(nodes, sel)
        assertEquals(1, match?.id)
    }

    @Test
    fun textContains_substring() {
        val sel = UiNodeSelector(textContains = "16:30")
        assertEquals(2, UiNodeSelectorMatcher.find(nodes, sel)?.id)
    }

    @Test
    fun contentDesc_substring() {
        val sel = UiNodeSelector(contentDesc = "Close")
        assertEquals(4, UiNodeSelectorMatcher.find(nodes, sel)?.id)
    }

    @Test
    fun resourceId_suffix() {
        val sel = UiNodeSelector(resourceId = "id/send_btn")
        assertEquals(1, UiNodeSelectorMatcher.find(nodes, sel)?.id)
    }

    @Test
    fun resourceId_fullPackage() {
        val sel = UiNodeSelector(resourceId = "alarm_row")
        val matches = UiNodeSelectorMatcher.findAll(nodes, sel)
        assertEquals(2, matches.size)
        assertEquals(2, matches[0].id)
        assertEquals(3, matches[1].id)
    }

    @Test
    fun className_suffix() {
        val sel = UiNodeSelector(className = "ImageButton")
        assertEquals(4, UiNodeSelectorMatcher.find(nodes, sel)?.id)
    }

    @Test
    fun clickableOnly_filters() {
        val sel = UiNodeSelector(textContains = "send", clickableOnly = true)
        // id=1 "Send" clickable; id=5 "send" not clickable
        assertEquals(1, UiNodeSelectorMatcher.find(nodes, sel)?.id)
    }

    @Test
    fun index_picksSecond() {
        val sel = UiNodeSelector(textContains = "Alarm", index = 1)
        assertEquals(3, UiNodeSelectorMatcher.find(nodes, sel)?.id)
    }

    @Test
    fun noMatch_returnsNull() {
        val sel = UiNodeSelector(text = "Missing")
        assertNull(UiNodeSelectorMatcher.find(nodes, sel))
    }

    @Test
    fun emptySelector_rejected() {
        assertFalse(UiNodeSelector().hasIdentifyingField())
        assertNull(UiNodeSelectorMatcher.find(nodes, UiNodeSelector()))
    }

    @Test
    fun fromFlat_requiresIdentifyingField() {
        assertNull(UiNodeSelector.fromFlat(clickableOnly = true, index = 1))
        assertNotNull(UiNodeSelector.fromFlat(textContains = "x"))
    }

    @Test
    fun argsParser_nestedAndFlat() {
        val nested = UiActionArgsParser.parse(
            """{"action":"click","selector":{"text_contains":"Send","clickable_only":true}}""",
        )
        assertEquals("click", nested.action)
        assertEquals("Send", nested.selector?.textContains)
        assertEquals(true, nested.selector?.clickableOnly)

        val flat = UiActionArgsParser.parse(
            """{"action":"click","resource_id":"send_btn","index":0}""",
        )
        assertEquals("send_btn", flat.selector?.resourceId)

        val setText = UiActionArgsParser.parse(
            """{"action":"set_text","node":3,"text":"hello"}""",
        )
        assertEquals("hello", setText.text)
        assertNull(setText.selector) // top-level text must not become selector
    }
}
