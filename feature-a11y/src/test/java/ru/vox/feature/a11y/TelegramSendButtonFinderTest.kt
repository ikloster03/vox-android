package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramSendButtonFinderTest {

    @Test
    fun matchesRussianSendContentDescription() {
        val nodes = listOf(
            composer(text = "Привет! Как дела?"),
            TelegramSendButtonFinder.NodeView(
                id = 2,
                desc = "Отправить",
                cls = "ImageView",
                clickable = true,
                left = 980,
                top = 2200,
                right = 1080,
                bottom = 2300,
            ),
        )
        val match = TelegramSendButtonFinder.find(nodes)
        assertNotNull(match)
        assertEquals(2, match!!.nodeId)
        assertEquals(TelegramSendButtonFinder.MatchMethod.DESC, match.method)
    }

    @Test
    fun matchesEnglishSendMessageLabel() {
        val nodes = listOf(
            composer(text = "Hi"),
            TelegramSendButtonFinder.NodeView(
                id = 7,
                desc = "Send message",
                cls = "ImageButton",
                clickable = true,
                left = 900,
                top = 2100,
                right = 1000,
                bottom = 2200,
            ),
        )
        val match = TelegramSendButtonFinder.find(nodes)!!
        assertEquals(7, match.nodeId)
        assertEquals(TelegramSendButtonFinder.MatchMethod.DESC, match.method)
    }

    @Test
    fun matchesSendViewIdWhenLabelMissing() {
        val nodes = listOf(
            composer(text = "текст"),
            TelegramSendButtonFinder.NodeView(
                id = 3,
                viewId = "chat_send_btn",
                cls = "FrameLayout",
                clickable = true,
                left = 950,
                top = 2200,
                right = 1050,
                bottom = 2300,
            ),
        )
        val match = TelegramSendButtonFinder.find(nodes)!!
        assertEquals(3, match.nodeId)
        assertEquals(TelegramSendButtonFinder.MatchMethod.VIEW_ID, match.method)
    }

    @Test
    fun geometricFallbackPicksClickableRightOfEditText() {
        val edit = composer(id = 1, text = "Привет! Как дела?", left = 40, top = 2200, right = 900, bottom = 2320)
        val send = TelegramSendButtonFinder.NodeView(
            id = 4,
            cls = "ImageView",
            clickable = true,
            left = 920,
            top = 2210,
            right = 1040,
            bottom = 2310,
        )
        val emoji = TelegramSendButtonFinder.NodeView(
            id = 2,
            cls = "ImageView",
            clickable = true,
            left = 10,
            top = 2210,
            right = 90,
            bottom = 2310,
        )
        val match = TelegramSendButtonFinder.find(listOf(edit, emoji, send))!!
        assertEquals(4, match.nodeId)
        assertEquals(TelegramSendButtonFinder.MatchMethod.BOUNDS, match.method)
    }

    @Test
    fun geometricFallbackAllowsNonClickableIconClassOnSameRow() {
        val edit = composer(id = 1, text = "ok", left = 50, top = 2000, right = 800, bottom = 2120)
        val icon = TelegramSendButtonFinder.NodeView(
            id = 9,
            cls = "android.widget.ImageView",
            clickable = false,
            left = 820,
            top = 2010,
            right = 940,
            bottom = 2110,
        )
        val match = TelegramSendButtonFinder.find(listOf(edit, icon))!!
        assertEquals(9, match.nodeId)
        assertEquals(TelegramSendButtonFinder.MatchMethod.BOUNDS, match.method)
    }

    @Test
    fun prefersLabelOverGeometry() {
        val edit = composer(text = "body", left = 0, top = 100, right = 500, bottom = 200)
        val geometric = TelegramSendButtonFinder.NodeView(
            id = 2,
            cls = "ImageView",
            clickable = true,
            left = 520,
            top = 110,
            right = 620,
            bottom = 190,
        )
        val labeled = TelegramSendButtonFinder.NodeView(
            id = 3,
            desc = "Send",
            cls = "View",
            clickable = false,
            left = 10,
            top = 10,
            right = 80,
            bottom = 80,
        )
        val match = TelegramSendButtonFinder.find(listOf(edit, geometric, labeled))!!
        assertEquals(3, match.nodeId)
        assertEquals(TelegramSendButtonFinder.MatchMethod.DESC, match.method)
    }

    @Test
    fun returnsNullWhenNoComposerAndNoLabel() {
        val nodes = listOf(
            TelegramSendButtonFinder.NodeView(
                id = 1,
                text = "Мама",
                cls = "TextView",
                left = 0,
                top = 0,
                right = 100,
                bottom = 50,
            ),
        )
        assertNull(TelegramSendButtonFinder.find(nodes))
    }

    @Test
    fun rowDiagnosticsListsComposerNeighbors() {
        val edit = composer(text = "x", left = 0, top = 100, right = 400, bottom = 200)
        val right = TelegramSendButtonFinder.NodeView(
            id = 2,
            cls = "ImageView",
            desc = "—",
            clickable = true,
            left = 420,
            top = 110,
            right = 500,
            bottom = 190,
        )
        val dump = TelegramSendButtonFinder.rowDiagnostics(listOf(edit, right))
        assertTrue(dump.contains("id=2"))
        assertTrue(dump.contains("ImageView"))
        assertTrue(dump.contains("clickable=true"))
    }

    @Test
    fun fromDistilledMapsBounds() {
        val distilled = listOf(
            ScreenDistiller.DistilledNode(
                id = 1,
                text = "Привет",
                cls = "EditText",
                editable = true,
                left = 10,
                top = 20,
                right = 300,
                bottom = 80,
            ),
            ScreenDistiller.DistilledNode(
                id = 2,
                desc = "Отправить",
                cls = "ImageView",
                clickable = true,
                left = 320,
                top = 20,
                right = 400,
                bottom = 80,
            ),
        )
        val match = TelegramSendButtonFinder.find(TelegramSendButtonFinder.fromDistilled(distilled))!!
        assertEquals(2, match.nodeId)
        assertEquals(TelegramSendButtonFinder.MatchMethod.DESC, match.method)
    }

    @Test
    fun pollConstantsCoverAnimationWindow() {
        assertTrue(TelegramSendButtonFinder.POLL_TIMEOUT_MS in 1500L..2000L)
        assertTrue(TelegramSendButtonFinder.POLL_INTERVAL_MS in 150L..200L)
        val steps = TelegramSendButtonFinder.POLL_TIMEOUT_MS / TelegramSendButtonFinder.POLL_INTERVAL_MS
        assertTrue(steps >= 8)
    }

    @Test
    fun ignoresAttachAndVoiceAndEmojiLabels() {
        assertTrue(TelegramSendButtonFinder.looksLikeNonSendControl("Прикрепить медиа"))
        assertTrue(TelegramSendButtonFinder.looksLikeNonSendControl("Attach file"))
        assertTrue(TelegramSendButtonFinder.looksLikeNonSendControl("Записать голосовое сообщение"))
        assertTrue(TelegramSendButtonFinder.looksLikeNonSendControl("Emoji"))
        assertFalse(TelegramSendButtonFinder.looksLikeSendLabel("Прикрепить медиа"))
        assertFalse(TelegramSendButtonFinder.looksLikeSendLabel("Записать голосовое сообщение"))
        assertTrue(TelegramSendButtonFinder.looksLikeSendLabel("Отправить"))
    }

    @Test
    fun geometricFallbackIgnoresAttachAndPicksRightmostSend() {
        val edit = composer(id = 1, text = "Я тебя люблю", left = 80, top = 2200, right = 780, bottom = 2320)
        val attach = TelegramSendButtonFinder.NodeView(
            id = 2,
            desc = "Прикрепить медиа",
            cls = "ImageView",
            clickable = true,
            left = 800,
            top = 2210,
            right = 900,
            bottom = 2310,
        )
        val send = TelegramSendButtonFinder.NodeView(
            id = 3,
            cls = "ImageView",
            clickable = true,
            left = 920,
            top = 2210,
            right = 1040,
            bottom = 2310,
        )
        val match = TelegramSendButtonFinder.find(listOf(edit, attach, send))!!
        assertEquals(3, match.nodeId)
        assertEquals(TelegramSendButtonFinder.MatchMethod.BOUNDS, match.method)
    }

    @Test
    fun geometricFallbackDoesNotClickAttachWhenAloneOnRow() {
        val edit = composer(id = 1, text = "Я тебя люблю", left = 80, top = 2200, right = 780, bottom = 2320)
        val attach = TelegramSendButtonFinder.NodeView(
            id = 2,
            desc = "Прикрепить медиа",
            cls = "ImageView",
            clickable = true,
            left = 900,
            top = 2210,
            right = 1020,
            bottom = 2310,
        )
        assertNull(TelegramSendButtonFinder.find(listOf(edit, attach)))
    }

    private fun composer(
        id: Int = 1,
        text: String,
        left: Int = 40,
        top: Int = 2200,
        right: Int = 900,
        bottom: Int = 2320,
    ) = TelegramSendButtonFinder.NodeView(
        id = id,
        text = text,
        desc = "Сообщение",
        cls = "EditText",
        editable = true,
        left = left,
        top = top,
        right = right,
        bottom = bottom,
    )
}
