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
    fun alarmListSwitchesGetDistinctRowContext() {
        val snapshots = listOf(
            ScreenDistiller.NodeSnapshot(
                text = "11:30",
                className = "android.widget.TextView",
                left = 40,
                top = 200,
                right = 200,
                bottom = 280,
            ),
            ScreenDistiller.NodeSnapshot(
                text = "сб | настольный теннис",
                className = "android.widget.TextView",
                left = 220,
                top = 210,
                right = 700,
                bottom = 270,
            ),
            ScreenDistiller.NodeSnapshot(
                text = "Включено",
                className = "android.widget.Switch",
                isClickable = true,
                isCheckable = true,
                isChecked = true,
                left = 720,
                top = 200,
                right = 900,
                bottom = 280,
            ),
            ScreenDistiller.NodeSnapshot(
                text = "16:30",
                className = "android.widget.TextView",
                left = 40,
                top = 320,
                right = 200,
                bottom = 400,
            ),
            ScreenDistiller.NodeSnapshot(
                text = "Однократно",
                className = "android.widget.TextView",
                left = 220,
                top = 330,
                right = 700,
                bottom = 390,
            ),
            ScreenDistiller.NodeSnapshot(
                text = "Включено",
                className = "android.widget.Switch",
                isClickable = true,
                isCheckable = true,
                isChecked = true,
                left = 720,
                top = 320,
                right = 900,
                bottom = 400,
            ),
            ScreenDistiller.NodeSnapshot(
                text = "Отправить",
                className = "android.widget.Button",
                isClickable = true,
                left = 40,
                top = 500,
                right = 300,
                bottom = 580,
            ),
        )
        val nodes = distiller.distillFromSnapshots(snapshots)
        val switch1130 = nodes.first { it.checked == true && it.top == 200 }
        val switch1630 = nodes.first { it.checked == true && it.top == 320 }
        assertTrue(switch1130.row!!.contains("11:30"))
        assertTrue(switch1130.row!!.contains("настольный теннис") || switch1130.row!!.contains("сб"))
        assertFalse(switch1130.row!!.contains("16:30"))
        assertTrue(switch1630.row!!.contains("16:30"))
        assertTrue(switch1630.row!!.contains("Однократно"))
        assertFalse(switch1630.row!!.contains("11:30"))
        val send = nodes.first { it.text == "Отправить" }
        assertEquals(null, send.row)
    }

    @Test
    fun miuiSlidingButtonAlarmRowsGetDistinctRowViaListItemKey() {
        val snapshots = listOf(
            ScreenDistiller.NodeSnapshot(
                text = "12:00",
                className = "android.widget.TextView",
                left = 40,
                top = 1320,
                right = 200,
                bottom = 1400,
                listItemKey = "alarm-12",
            ),
            ScreenDistiller.NodeSnapshot(
                text = "По будням | мит",
                className = "android.widget.TextView",
                left = 220,
                top = 1330,
                right = 900,
                bottom = 1390,
                listItemKey = "alarm-12",
            ),
            ScreenDistiller.NodeSnapshot(
                contentDescription = "Будильник",
                className = "miuix.slidingwidget.widget.SlidingButton",
                isClickable = true,
                isCheckable = true,
                isChecked = true,
                left = 981,
                top = 1321,
                right = 1133,
                bottom = 1420,
                listItemKey = "alarm-12",
            ),
            ScreenDistiller.NodeSnapshot(
                text = "16:30",
                className = "android.widget.TextView",
                left = 40,
                top = 1500,
                right = 200,
                bottom = 1580,
                listItemKey = "alarm-1630",
            ),
            ScreenDistiller.NodeSnapshot(
                text = "Однократно",
                className = "android.widget.TextView",
                left = 220,
                top = 1510,
                right = 900,
                bottom = 1570,
                listItemKey = "alarm-1630",
            ),
            ScreenDistiller.NodeSnapshot(
                contentDescription = "Будильник",
                className = "miuix.slidingwidget.widget.SlidingButton",
                isClickable = true,
                isCheckable = true,
                isChecked = true,
                left = 981,
                top = 1501,
                right = 1133,
                bottom = 1600,
                listItemKey = "alarm-1630",
            ),
        )
        val nodes = distiller.distillFromSnapshots(snapshots)
        val toggle1200 = nodes.first { it.top == 1321 }
        val toggle1630 = nodes.first { it.top == 1501 }
        assertEquals(true, toggle1200.checked)
        assertEquals(true, toggle1630.checked)
        assertEquals("SlidingButton", toggle1200.cls)
        assertTrue(toggle1200.row!!.contains("12:00"))
        assertTrue(toggle1200.row!!.contains("мит") || toggle1200.row!!.contains("будням"))
        assertFalse(toggle1200.row!!.contains("16:30"))
        assertTrue(toggle1630.row!!.contains("16:30"))
        assertTrue(toggle1630.row!!.contains("Однократно"))
        assertFalse(toggle1630.row!!.contains("12:00"))
    }

    @Test
    fun largestScrollableNodeIdPrefersInnermostVerticalList() {
        val nodes = listOf(
            ScreenDistiller.DistilledNode(
                id = 1,
                cls = "ViewPager2",
                scrollable = true,
                left = 0,
                top = 0,
                right = 800,
                bottom = 1200,
                canScrollLeft = true,
                canScrollRight = true,
            ),
            ScreenDistiller.DistilledNode(
                id = 2,
                cls = "RecyclerView",
                scrollable = true,
                left = 0,
                top = 100,
                right = 800,
                bottom = 1100,
                collectionRows = 6,
                collectionCols = 1,
                canScrollDown = true,
                canScrollUp = true,
            ),
            ScreenDistiller.DistilledNode(
                id = 3,
                scrollable = false,
                left = 0,
                top = 0,
                right = 2000,
                bottom = 2000,
            ),
        )
        assertEquals(2, ScrollTargetPolicy.selectVerticalTarget(ScrollTargetPolicy.fromDistilled(nodes))?.id)
        val json = distiller.encode(nodes)
        assertFalse(json.contains("canScroll"))
        assertFalse(json.contains("collectionRows"))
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
