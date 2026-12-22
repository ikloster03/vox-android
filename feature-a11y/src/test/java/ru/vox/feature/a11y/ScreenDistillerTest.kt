package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenDistillerTest {

    private val distiller = ScreenDistiller(maxNodes = 10, maxTextLength = 20)

    @Test
    fun keepsInteractiveAndTextNodes() {
        val snapshots = listOf(
            ScreenDistiller.NodeSnapshot(
                text = "Отправить",
                className = "android.widget.Button",
                isClickable = true,
            ),
            ScreenDistiller.NodeSnapshot(
                text = "Привет из чата",
                className = "android.widget.TextView",
            ),
            ScreenDistiller.NodeSnapshot(
                text = "",
                className = "android.view.View",
                isVisibleToUser = true,
            ),
        )

        val nodes = distiller.distillFromSnapshots(snapshots)
        assertEquals(2, nodes.size)
        assertEquals(1, nodes[0].id)
        assertEquals("Отправить", nodes[0].text)
        assertTrue(nodes[0].clickable)
        assertEquals("Привет из чата", nodes[1].text)
    }

    @Test
    fun truncatesLongTextAndLimitsCount() {
        val snapshots = (1..20).map { index ->
            ScreenDistiller.NodeSnapshot(
                text = "x".repeat(50) + index,
                isClickable = true,
            )
        }
        val nodes = distiller.distillFromSnapshots(snapshots)
        assertEquals(10, nodes.size)
        assertEquals(20, nodes[0].text!!.length)
        assertEquals(10, nodes.last().id)
    }

    @Test
    fun dropsInvisibleNodes() {
        val nodes = distiller.distillFromSnapshots(
            listOf(
                ScreenDistiller.NodeSnapshot(
                    text = "скрыто",
                    isClickable = true,
                    isVisibleToUser = false,
                ),
            ),
        )
        assertTrue(nodes.isEmpty())
    }

    @Test
    fun keepsHintStateAndPaneTitleAsSpokenText() {
        val nodes = distiller.distillFromSnapshots(
            listOf(
                ScreenDistiller.NodeSnapshot(
                    hintText = "Сообщение",
                    className = "android.widget.EditText",
                    isEditable = true,
                ),
                ScreenDistiller.NodeSnapshot(
                    stateDescription = "+5°",
                    className = "android.widget.TextView",
                ),
                ScreenDistiller.NodeSnapshot(
                    paneTitle = "Коньково",
                    className = "android.widget.FrameLayout",
                ),
            ),
        )
        assertEquals(3, nodes.size)
        assertEquals("Сообщение", nodes[0].text)
        assertEquals("+5°", nodes[1].text)
        assertEquals("Коньково", nodes[2].text)
    }

    @Test
    fun serializesCompactJson() {
        val nodes = distiller.distillFromSnapshots(
            listOf(
                ScreenDistiller.NodeSnapshot(
                    text = "Поиск",
                    contentDescription = "Search",
                    className = "android.widget.EditText",
                    viewIdResourceName = "org.telegram.messenger:id/search_field",
                    isEditable = true,
                    packageName = "org.telegram.messenger",
                ),
            ),
        )
        val json = kotlinx.serialization.json.Json.encodeToString(
            kotlinx.serialization.builtins.ListSerializer(ScreenDistiller.DistilledNode.serializer()),
            nodes,
        )
        assertTrue(json.contains("\"id\":1"))
        assertTrue(json.contains("Поиск"))
        assertTrue(json.contains("search_field"))
        assertFalse(json.contains("\n"))
    }

    @Test
    fun preservesBoundsForGeometricClickFallback() {
        val nodes = distiller.distillFromSnapshots(
            listOf(
                ScreenDistiller.NodeSnapshot(
                    text = "Привет! Как дела?",
                    className = "android.widget.EditText",
                    isEditable = true,
                    left = 40,
                    top = 2200,
                    right = 900,
                    bottom = 2320,
                ),
                ScreenDistiller.NodeSnapshot(
                    contentDescription = "Отправить",
                    className = "android.widget.ImageView",
                    isClickable = true,
                    left = 920,
                    top = 2210,
                    right = 1040,
                    bottom = 2310,
                ),
            ),
        )
        assertEquals(2, nodes.size)
        assertEquals(40, nodes[0].left)
        assertEquals(2320, nodes[0].bottom)
        assertEquals(920, nodes[1].left)
        assertEquals(1040, nodes[1].right)
        val match = TelegramSendButtonFinder.find(TelegramSendButtonFinder.fromDistilled(nodes))
        assertEquals(2, match!!.nodeId)
    }
}
