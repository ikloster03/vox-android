package ru.vox.feature.a11y

/** Re-finds a distilled node in a fresh snapshot by content and position. */
object ScenarioNodeRematch {
    fun find(
        expected: ScreenDistiller.DistilledNode,
        live: List<ScreenDistiller.DistilledNode>,
    ): ScreenDistiller.DistilledNode? {
        val sameId = live.firstOrNull { it.id == expected.id }
        if (sameId != null && same(expected, sameId)) return sameId
        return live.filter { same(expected, it) }.singleOrNull()
    }

    private fun same(a: ScreenDistiller.DistilledNode, b: ScreenDistiller.DistilledNode): Boolean =
        a.text == b.text && a.desc == b.desc && a.cls == b.cls && a.viewId == b.viewId &&
            a.left == b.left && a.top == b.top && a.right == b.right && a.bottom == b.bottom &&
            a.checked == b.checked && a.row == b.row
}
