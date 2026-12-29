package ru.vox.feature.a11y

import kotlin.math.abs

/** Re-finds a distilled node in a fresh snapshot by content and position. */
object ScenarioNodeRematch {
    private const val DRIFT_PX = 24
    private val DIGITS = Regex("""\d+""")

    fun find(
        expected: ScreenDistiller.DistilledNode,
        live: List<ScreenDistiller.DistilledNode>,
    ): ScreenDistiller.DistilledNode? {
        val sameId = live.firstOrNull { it.id == expected.id }
        if (sameId != null && same(expected, sameId)) return sameId
        val exact = live.filter { same(expected, it) }
        if (exact.isNotEmpty()) return exact.singleOrNull()
        // Ticking clocks and media players change digits between read and press.
        return live.filter { stable(expected, it) }.singleOrNull()
    }

    private fun same(a: ScreenDistiller.DistilledNode, b: ScreenDistiller.DistilledNode): Boolean =
        a.text == b.text && a.desc == b.desc && a.cls == b.cls && a.viewId == b.viewId &&
            a.left == b.left && a.top == b.top && a.right == b.right && a.bottom == b.bottom &&
            a.checked == b.checked && a.row == b.row

    private fun stable(a: ScreenDistiller.DistilledNode, b: ScreenDistiller.DistilledNode): Boolean {
        if (a.checked != null || ToggleSetPolicy.isToggleLike(a)) return false
        if (a.cls != b.cls || a.viewId != b.viewId || a.checked != b.checked) return false
        if (a.clickable != b.clickable || a.editable != b.editable) return false
        if (a.text.isNullOrBlank() && a.desc.isNullOrBlank() && a.viewId.isNullOrBlank()) return false
        return mask(a.text) == mask(b.text) && mask(a.desc) == mask(b.desc) &&
            mask(a.row) == mask(b.row) &&
            near(a.left, b.left) && near(a.top, b.top) && near(a.right, b.right) && near(a.bottom, b.bottom)
    }

    private fun mask(s: String?): String? = s?.replace(DIGITS, "#")

    private fun near(a: Int?, b: Int?): Boolean =
        if (a == null || b == null) a == b else abs(a - b) <= DRIFT_PX
}
