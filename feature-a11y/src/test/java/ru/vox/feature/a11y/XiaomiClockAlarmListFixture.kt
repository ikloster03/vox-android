package ru.vox.feature.a11y

/**
 * JVM fixture matching the Xiaomi 17 / HyperOS Clock Alarm tab from diagnostics
 * (Vox 0.26.0): rows 12:00 ON, 13:30 OFF, duplicate 14:00s, 14:32 OFF, 19:00s,
 * bottom tabs, and a FAB overlapping the last row switch.
 */
object XiaomiClockAlarmListFixture {

    const val SCREEN_W = 1220
    const val SCREEN_H = 2650

    fun nodes(): List<ScreenDistiller.DistilledNode> {
        val rows = listOf(
            AlarmRow("12:00", "По будням | мит", checked = true, top = 360),
            AlarmRow("13:30", "Однократно", checked = false, top = 640),
            AlarmRow("14:00", "пт | AI мит", checked = false, top = 920),
            AlarmRow("14:00", "Однократно", checked = false, top = 1200),
            AlarmRow("14:32", "Однократно", checked = false, top = 1480),
            AlarmRow("19:00", "вт | ДнД", checked = false, top = 1760),
            AlarmRow("19:00", "чт | настольный теннис", checked = false, top = 2040),
        )
        val out = mutableListOf<ScreenDistiller.DistilledNode>()
        var id = 1
        out += node(
            id = id++,
            cls = "OriginalViewPager",
            viewId = "viewpager",
            scrollable = true,
            left = 0,
            top = 200,
            right = SCREEN_W,
            bottom = 2500,
            canScrollLeft = true,
            canScrollRight = true,
        )
        out += node(
            id = id++,
            cls = "RecyclerView",
            scrollable = true,
            left = 0,
            top = 320,
            right = SCREEN_W,
            bottom = 2400,
            collectionRows = rows.size,
            collectionCols = 1,
            canScrollDown = true,
            canScrollUp = true,
            canScrollForward = true,
            canScrollBackward = true,
        )
        for (row in rows) {
            val timeId = id++
            val subId = id++
            val switchId = id++
            out += node(
                id = timeId,
                text = row.time,
                left = 48,
                top = row.top,
                right = 280,
                bottom = row.top + 100,
            )
            out += node(
                id = subId,
                text = row.subtitle,
                left = 48,
                top = row.top + 100,
                right = 900,
                bottom = row.top + 160,
            )
            out += node(
                id = switchId,
                text = if (row.checked) "Включено" else "Отключено",
                desc = "Будильник",
                cls = "SlidingButton",
                clickable = true,
                checked = row.checked,
                left = 981,
                top = row.top + 40,
                right = 1133,
                bottom = row.top + 140,
                row = "${row.time}, ${row.subtitle}",
            )
        }
        // Bottom tabs
        val tabTop = 2504
        val tabBottom = 2603
        val tabs = listOf("Будильник", "Мировые часы", "Секундомер", "Таймер")
        val tabW = SCREEN_W / tabs.size
        tabs.forEachIndexed { index, label ->
            out += node(
                id = id++,
                text = label,
                clickable = true,
                selected = index == 0,
                left = index * tabW,
                top = tabTop,
                right = (index + 1) * tabW,
                bottom = tabBottom,
            )
        }
        // FAB overlapping last row switch center (HyperOS Clock layout).
        out += node(
            id = id,
            text = "+",
            desc = "Добавить",
            cls = "FloatingActionButton",
            clickable = true,
            left = 1000,
            top = 2050,
            right = 1180,
            bottom = 2230,
        )
        return out
    }

    fun distilledViaSnapshots(): List<ScreenDistiller.DistilledNode> {
        val snapshots = mutableListOf<ScreenDistiller.NodeSnapshot>()
        val rows = listOf(
            Triple("12:00", "По будням | мит", true),
            Triple("13:30", "Однократно", false),
            Triple("14:00", "пт | AI мит", false),
            Triple("14:00", "Однократно", false),
            Triple("14:32", "Однократно", false),
            Triple("19:00", "вт | ДнД", false),
            Triple("19:00", "чт | настольный теннис", false),
        )
        rows.forEachIndexed { index, (time, subtitle, checked) ->
            val top = 360 + index * 280
            val key = "alarm-$time-$index"
            snapshots += ScreenDistiller.NodeSnapshot(
                text = time,
                className = "android.widget.TextView",
                left = 48,
                top = top,
                right = 280,
                bottom = top + 100,
                listItemKey = key,
            )
            snapshots += ScreenDistiller.NodeSnapshot(
                text = subtitle,
                className = "android.widget.TextView",
                left = 48,
                top = top + 100,
                right = 900,
                bottom = top + 160,
                listItemKey = key,
            )
            snapshots += ScreenDistiller.NodeSnapshot(
                text = if (checked) "Включено" else "Отключено",
                contentDescription = "Будильник",
                className = "miuix.slidingwidget.widget.SlidingButton",
                isClickable = true,
                isCheckable = true,
                isChecked = checked,
                left = 981,
                top = top + 40,
                right = 1133,
                bottom = top + 140,
                listItemKey = key,
            )
        }
        snapshots += ScreenDistiller.NodeSnapshot(
            text = "+",
            contentDescription = "Добавить",
            className = "com.google.android.material.floatingactionbutton.FloatingActionButton",
            isClickable = true,
            left = 1000,
            top = 2050,
            right = 1180,
            bottom = 2230,
        )
        return ScreenDistiller().distillFromSnapshots(snapshots)
    }

    private data class AlarmRow(
        val time: String,
        val subtitle: String,
        val checked: Boolean,
        val top: Int,
    )

    private fun node(
        id: Int,
        text: String? = null,
        desc: String? = null,
        cls: String? = null,
        viewId: String? = null,
        clickable: Boolean = false,
        scrollable: Boolean = false,
        checked: Boolean? = null,
        selected: Boolean? = null,
        left: Int? = null,
        top: Int? = null,
        right: Int? = null,
        bottom: Int? = null,
        row: String? = null,
        collectionRows: Int? = null,
        collectionCols: Int? = null,
        canScrollDown: Boolean? = null,
        canScrollUp: Boolean? = null,
        canScrollLeft: Boolean? = null,
        canScrollRight: Boolean? = null,
        canScrollForward: Boolean? = null,
        canScrollBackward: Boolean? = null,
    ) = ScreenDistiller.DistilledNode(
        id = id,
        text = text,
        desc = desc,
        cls = cls,
        viewId = viewId,
        clickable = clickable,
        scrollable = scrollable,
        checked = checked,
        selected = selected,
        left = left,
        top = top,
        right = right,
        bottom = bottom,
        row = row,
        collectionRows = collectionRows,
        collectionCols = collectionCols,
        canScrollDown = canScrollDown,
        canScrollUp = canScrollUp,
        canScrollLeft = canScrollLeft,
        canScrollRight = canScrollRight,
        canScrollForward = canScrollForward,
        canScrollBackward = canScrollBackward,
    )
}
