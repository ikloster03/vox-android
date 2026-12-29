package ru.vox.feature.a11y

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure policy for vertical scrolling: pick the innermost vertical list/scroll
 * container, never a horizontal pager/tab strip; detect tab changes after a
 * scroll; compute strictly vertical gesture geometry.
 *
 * Android `AccessibilityNodeInfo` I/O stays in [VoxAccessibilityService].
 */
object ScrollTargetPolicy {

    /** One bounded recovery retry after a scroll that changed the tab. */
    const val MAX_TAB_REVERT_RETRIES = 1
    const val VERTICAL_MARGIN_FRACTION = 0.15f
    const val GESTURE_DURATION_MS = 320L
    const val REVERTED_LOG = "scroll changed tab — reverted"

    private const val MIN_SWIPE_PX = 80
    private const val INNER_MIN_AREA_FRACTION = 0.4

    enum class Direction {
        DOWN,
        UP,
    }

    enum class ScrollMethod(val logName: String) {
        ACTION_DIRECTIONAL("action"),
        ACTION_FORWARD_BACKWARD("action"),
        GESTURE("gesture"),
    }

    data class ScrollActions(
        val down: Boolean = false,
        val up: Boolean = false,
        val left: Boolean = false,
        val right: Boolean = false,
        val forward: Boolean = false,
        val backward: Boolean = false,
    ) {
        val hasVerticalDirectional: Boolean get() = down || up
        val hasHorizontal: Boolean get() = left || right
        val any: Boolean get() = hasVerticalDirectional || hasHorizontal || forward || backward
        val horizontalOnly: Boolean get() = hasHorizontal && !hasVerticalDirectional

        fun directional(direction: Direction): Boolean =
            if (direction == Direction.DOWN) down else up

        fun forwardBackward(direction: Direction): Boolean =
            if (direction == Direction.DOWN) forward else backward
    }

    data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width: Int get() = (right - left).coerceAtLeast(0)
        val height: Int get() = (bottom - top).coerceAtLeast(0)
        val area: Long get() = width.toLong() * height
        val centerY: Int get() = top + height / 2

        fun contains(other: Bounds): Boolean =
            left <= other.left && top <= other.top && right >= other.right && bottom >= other.bottom

        fun intersect(other: Bounds): Bounds? {
            val r = Bounds(
                max(left, other.left),
                max(top, other.top),
                min(right, other.right),
                min(bottom, other.bottom),
            )
            return r.takeIf { it.area > 0 }
        }

        override fun toString(): String = "[$left,$top,$right,$bottom]"
    }

    data class Candidate(
        val id: Int,
        val cls: String? = null,
        val viewId: String? = null,
        val text: String? = null,
        val desc: String? = null,
        val clickable: Boolean = false,
        val editable: Boolean = false,
        val scrollable: Boolean = false,
        val selected: Boolean? = null,
        val checked: Boolean? = null,
        val left: Int? = null,
        val top: Int? = null,
        val right: Int? = null,
        val bottom: Int? = null,
        val collectionRows: Int? = null,
        val collectionCols: Int? = null,
        val collectionHierarchical: Boolean = false,
        val pagerChild: Boolean = false,
        val actions: ScrollActions = ScrollActions(),
    ) {
        val bounds: Bounds?
            get() {
                val b = Bounds(left ?: return null, top ?: return null, right ?: return null, bottom ?: return null)
                return b.takeIf { it.area > 0 }
            }
        val width: Int get() = bounds?.width ?: 0
        val height: Int get() = bounds?.height ?: 0
        val area: Long get() = bounds?.area ?: 0L
        val simpleClass: String get() = simpleClassOf(cls)
        val label: String
            get() = (text?.takeIf { it.isNotBlank() } ?: desc?.takeIf { it.isNotBlank() }).orEmpty().trim()
    }

    data class Selection(
        val id: Int,
        val cls: String?,
        val bounds: Bounds,
        val key: String,
        val preferredMethod: ScrollMethod,
    )

    data class TabFingerprint(
        val label: String,
        val nodeId: Int,
        val strip: Bounds,
        val isTab: Boolean,
    )

    data class VerticalSwipe(
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float,
        val durationMs: Long = GESTURE_DURATION_MS,
    )

    data class GuardedScrollResult(
        val ok: Boolean,
        val node: ScreenDistiller.DistilledNode?,
        val method: ScrollMethod?,
        val attempts: Int,
        val revertedTab: Boolean,
        val message: String?,
    )

    /** Remembers scroll targets that changed the tab, per app screen. */
    class ExclusionMemory {
        private val byScreen = LinkedHashMap<String, MutableSet<String>>()

        @Synchronized
        fun excluded(screen: String): Set<String> = byScreen[screen]?.toSet().orEmpty()

        @Synchronized
        fun exclude(screen: String, key: String) {
            if (byScreen.size >= 16 && screen !in byScreen) {
                byScreen.remove(byScreen.keys.first())
            }
            byScreen.getOrPut(screen) { mutableSetOf() } += key
        }
    }

    private val VERTICAL_LIST_CLASSES = setOf(
        "RecyclerView",
        "ListView",
        "ScrollView",
        "NestedScrollView",
        "AbsListView",
        "GridView",
        "ExpandableListView",
    )

    private val PAGER_CLASSES = setOf("ViewPager", "ViewPager2")

    private val TAB_STRIP_CLASSES = setOf(
        "HorizontalScrollView",
        "TabLayout",
        "TabHost",
        "TabWidget",
        "SlidingTabLayout",
        "PagerTabStrip",
        "PagerTitleStrip",
        "BottomNavigationView",
    )

    private val NON_LIST_CLASSES = setOf(
        "SeekBar",
        "Slider",
        "NumberPicker",
        "EditText",
        "AbsSeekBar",
        "RatingBar",
    )

    private val HORIZONTAL_ID_HINTS = listOf("pager", "tab_layout", "tablayout", "tabs", "tab_strip", "carousel")

    private val SELECTED_MARKERS = listOf(
        "выбрано", "выбран", "выбрана", "не выбрано", "не выбран", "не выбрана",
        "selected", "not selected", "unselected",
    )

    private fun simpleClassOf(cls: String?): String = cls?.substringAfterLast('.')?.trim().orEmpty()

    fun isPagerClass(cls: String?): Boolean {
        val simple = simpleClassOf(cls)
        return simple in PAGER_CLASSES || simple.endsWith("ViewPager") || simple.endsWith("ViewPager2")
    }

    fun fromDistilled(node: ScreenDistiller.DistilledNode): Candidate =
        Candidate(
            id = node.id,
            cls = node.cls,
            viewId = node.viewId,
            text = node.text,
            desc = node.desc,
            clickable = node.clickable,
            editable = node.editable,
            scrollable = node.scrollable,
            selected = node.selected,
            checked = node.checked,
            left = node.left,
            top = node.top,
            right = node.right,
            bottom = node.bottom,
            collectionRows = node.collectionRows,
            collectionCols = node.collectionCols,
            collectionHierarchical = node.collectionHierarchical == true,
            pagerChild = node.pagerChild,
            actions = ScrollActions(
                down = node.canScrollDown == true,
                up = node.canScrollUp == true,
                left = node.canScrollLeft == true,
                right = node.canScrollRight == true,
                forward = node.canScrollForward == true,
                backward = node.canScrollBackward == true,
            ),
        )

    fun fromDistilled(nodes: List<ScreenDistiller.DistilledNode>): List<Candidate> =
        nodes.map { fromDistilled(it) }

    fun isHorizontalPagerOrStrip(candidate: Candidate): Boolean {
        val cls = candidate.simpleClass
        if (isPagerClass(cls) || cls in TAB_STRIP_CLASSES || cls.endsWith("TabLayout")) return true
        if (candidate.actions.horizontalOnly) return true
        if (candidate.actions.hasVerticalDirectional) return false
        if (candidate.pagerChild) return true
        val rows = candidate.collectionRows
        val cols = candidate.collectionCols
        if (rows != null && cols != null && rows >= 0 && cols > rows) return true
        val id = candidate.viewId?.lowercase().orEmpty()
        if (id.isNotEmpty() && HORIZONTAL_ID_HINTS.any { it in id }) return true
        // A thin, wide scrollable strip is a tab row or carousel.
        return candidate.scrollable && candidate.height > 0 && candidate.width >= candidate.height * 4
    }

    fun isVerticallyScrollableCandidate(candidate: Candidate): Boolean {
        if (!candidate.scrollable || candidate.editable) return false
        if (candidate.area <= 0L) return false
        if (candidate.simpleClass in NON_LIST_CLASSES) return false
        if (isHorizontalPagerOrStrip(candidate)) return false
        if (candidate.actions.hasVerticalDirectional) return true
        if (candidate.simpleClass in VERTICAL_LIST_CLASSES) return true
        if (candidate.collectionHierarchical) return true
        val rows = candidate.collectionRows
        if (rows != null && rows > 1) return true
        // Unknown scrollable containers are accepted unless they look like a wide strip.
        return candidate.width <= candidate.height * 2
    }

    fun targetKey(candidate: Candidate): String {
        val b = candidate.bounds
        val geometry = b?.let { "${it.left / 16},${it.top / 16},${it.right / 16},${it.bottom / 16}" }.orEmpty()
        return "${candidate.simpleClass}|${candidate.viewId.orEmpty()}|$geometry"
    }

    fun screenBounds(candidates: List<Candidate>): Bounds? {
        val all = candidates.mapNotNull { it.bounds }
        if (all.isEmpty()) return null
        return Bounds(
            all.minOf { it.left },
            all.minOf { it.top },
            all.maxOf { it.right },
            all.maxOf { it.bottom },
        )
    }

    /**
     * Picks the innermost vertical container. [preferredId] is an explicit caller
     * target: kept when it is itself vertical, otherwise redirected to the vertical
     * container inside it (pager) or around it (list item).
     */
    fun selectVerticalTarget(
        candidates: List<Candidate>,
        excludedKeys: Set<String> = emptySet(),
        direction: Direction = Direction.DOWN,
        preferredId: Int? = null,
    ): Selection? {
        val screen = screenBounds(candidates) ?: return null
        val content = contentArea(candidates, screen)
        val vertical = candidates.filter { c ->
            isVerticallyScrollableCandidate(c) &&
                targetKey(c) !in excludedKeys &&
                c.bounds?.intersect(content) != null
        }
        if (vertical.isEmpty()) return null

        val preferred = preferredId?.let { id -> candidates.firstOrNull { it.id == id } }
        if (preferred != null) {
            if (preferred in vertical) return selectionOf(preferred, direction)
            val pb = preferred.bounds
            if (pb != null) {
                val inside = vertical.filter { pb.contains(it.bounds!!) }
                if (inside.isNotEmpty()) return selectionOf(pickInnermost(inside), direction)
                val around = vertical.filter { it.bounds!!.contains(pb) }
                if (around.isNotEmpty()) return selectionOf(around.minBy { it.area }, direction)
            }
        }
        return selectionOf(pickInnermost(vertical), direction)
    }

    private fun pickInnermost(vertical: List<Candidate>): Candidate {
        val innermost = vertical.filter { outer ->
            val ob = outer.bounds!!
            vertical.none { inner ->
                inner.id != outer.id &&
                    inner.area < outer.area &&
                    inner.area >= outer.area * INNER_MIN_AREA_FRACTION &&
                    ob.contains(inner.bounds!!)
            }
        }.ifEmpty { vertical }
        val largest = innermost.maxOf { it.area }
        // Among containers of comparable size prefer real lists; otherwise the main content.
        return innermost
            .filter { it.area >= largest * INNER_MIN_AREA_FRACTION }
            .maxWith(compareBy<Candidate> { listScore(it) }.thenBy { it.area })
    }

    private fun selectionOf(candidate: Candidate, direction: Direction) = Selection(
        id = candidate.id,
        cls = candidate.cls,
        bounds = candidate.bounds!!,
        key = targetKey(candidate),
        preferredMethod = preferredMethod(candidate.actions, direction),
    )

    private fun listScore(candidate: Candidate): Int {
        var score = 0
        if (candidate.simpleClass in VERTICAL_LIST_CLASSES) score += 2
        if ((candidate.collectionRows ?: 0) > 1 || candidate.collectionHierarchical) score += 1
        if (candidate.actions.hasVerticalDirectional) score += 1
        if (candidate.height >= candidate.width) score += 1
        return score
    }

    fun preferredMethod(actions: ScrollActions, direction: Direction): ScrollMethod = when {
        actions.directional(direction) -> ScrollMethod.ACTION_DIRECTIONAL
        actions.forwardBackward(direction) -> ScrollMethod.ACTION_FORWARD_BACKWARD
        else -> ScrollMethod.GESTURE
    }

    /**
     * True when the node advertises scrolling only in the opposite direction,
     * i.e. it is already at the end of the list.
     */
    fun isAtEnd(actions: ScrollActions, direction: Direction): Boolean {
        val opposite = if (direction == Direction.DOWN) Direction.UP else Direction.DOWN
        val canMove = actions.directional(direction) || actions.forwardBackward(direction)
        val canMoveBack = actions.directional(opposite) || actions.forwardBackward(opposite)
        return !canMove && canMoveBack
    }

    // ---- Tab detection ----

    private fun normalizeTabLabel(label: String): String =
        label.split('·', ',')
            .map { it.trim() }
            .filter { part -> part.isNotEmpty() && part.lowercase() !in SELECTED_MARKERS }
            .joinToString(" ")
            .trim()

    private fun isTabSelected(c: Candidate): Boolean {
        if (c.selected == true || c.checked == true) return true
        val parts = c.label.split('·', ',').map { it.trim().lowercase() }
        return parts.drop(1).any { it == "выбрано" || it == "выбран" || it == "выбрана" || it == "selected" }
    }

    private fun isTabLike(c: Candidate, screen: Bounds): Boolean {
        val b = c.bounds ?: return false
        if (c.scrollable || c.editable) return false
        if (ScreenDistiller.isToggleClass(c.simpleClass)) return false
        if (b.height > screen.height * 0.15 || b.width > screen.width * 0.6) return false
        val inChrome = b.centerY <= screen.top + screen.height * 0.3 ||
            b.centerY >= screen.top + screen.height * 0.75
        if (!inChrome) return false
        val label = normalizeTabLabel(c.label)
        return label.isNotEmpty() && label.length <= 40
    }

    private data class TabStrip(val tabs: List<Candidate>, val bounds: Bounds)

    private fun findTabStrip(candidates: List<Candidate>, screen: Bounds): TabStrip? {
        val lists = candidates.filter { isVerticallyScrollableCandidate(it) }.mapNotNull { it.bounds }
        val tabLike = candidates.filter { c ->
            isTabLike(c, screen) && lists.none { list -> list.contains(c.bounds!!) && list.area > c.area }
        }
        val selected = tabLike.filter { isTabSelected(it) }
        for (anchor in selected) {
            val ab = anchor.bounds!!
            val row = tabLike.filter { other ->
                val ob = other.bounds!!
                abs(ob.centerY - ab.centerY) <= max(ab.height, ob.height) / 2
            }
            val distinct = row.distinctBy { normalizeTabLabel(it.label).lowercase() }
            if (distinct.size < 2) continue
            val selectedLabels = row.filter { isTabSelected(it) }
                .map { normalizeTabLabel(it.label).lowercase() }
                .distinct()
            if (selectedLabels.size != 1) continue
            // Tabs sit side by side.
            val xs = distinct.map { it.bounds!!.left }.distinct()
            if (xs.size < 2) continue
            val strip = Bounds(
                row.minOf { it.bounds!!.left },
                row.minOf { it.bounds!!.top },
                row.maxOf { it.bounds!!.right },
                row.maxOf { it.bounds!!.bottom },
            )
            return TabStrip(row, strip)
        }
        return null
    }

    private fun tabStripBounds(candidates: List<Candidate>, screen: Bounds): Bounds? {
        findTabStrip(candidates, screen)?.let { return it.bounds }
        return candidates.firstOrNull { c ->
            (c.simpleClass in TAB_STRIP_CLASSES || c.simpleClass.endsWith("TabLayout")) &&
                c.bounds != null && c.height <= screen.height * 0.2
        }?.bounds
    }

    private fun contentArea(candidates: List<Candidate>, screen: Bounds): Bounds {
        val strip = tabStripBounds(candidates, screen) ?: return screen
        val trimmed = if (strip.centerY < screen.centerY) {
            screen.copy(top = max(screen.top, strip.bottom))
        } else {
            screen.copy(bottom = min(screen.bottom, strip.top))
        }
        return trimmed.takeIf { it.area > 0 } ?: screen
    }

    fun captureTabFingerprint(candidates: List<Candidate>): TabFingerprint? {
        val screen = screenBounds(candidates) ?: return null
        val strip = findTabStrip(candidates, screen)
        if (strip != null) {
            val tab = strip.tabs.first { isTabSelected(it) }
            return TabFingerprint(normalizeTabLabel(tab.label), tab.id, strip.bounds, isTab = true)
        }
        // Title fallback only on screens that actually page horizontally.
        val hasPager = candidates.any { it.scrollable && isHorizontalPagerOrStrip(it) }
        if (!hasPager) return null
        val lists = candidates.filter { isVerticallyScrollableCandidate(it) }.mapNotNull { it.bounds }
        val title = candidates
            .filter { c ->
                val b = c.bounds ?: return@filter false
                !c.scrollable && !c.editable && c.checked == null && c.label.isNotBlank() &&
                    b.top <= screen.top + screen.height * 0.15 && b.height <= screen.height * 0.12 &&
                    lists.none { it.contains(b) }
            }
            .minByOrNull { it.bounds!!.top } ?: return null
        return TabFingerprint(normalizeTabLabel(title.label), title.id, title.bounds!!, isTab = false)
    }

    fun captureTabFingerprintFromDistilled(nodes: List<ScreenDistiller.DistilledNode>): TabFingerprint? =
        captureTabFingerprint(fromDistilled(nodes))

    fun tabChanged(before: TabFingerprint?, after: TabFingerprint?): Boolean {
        if (before == null || after == null) return false
        if (before.isTab != after.isTab) return false
        return !before.label.equals(after.label, ignoreCase = true)
    }

    /** Finds the previously selected tab on the current screen; never reuses a stale id. */
    fun findTabRestoreTarget(candidates: List<Candidate>, before: TabFingerprint): Int? {
        val screen = screenBounds(candidates) ?: return null
        val matches = candidates.filter { c ->
            val b = c.bounds ?: return@filter false
            if (c.scrollable || !normalizeTabLabel(c.label).equals(before.label, ignoreCase = true)) {
                return@filter false
            }
            if (before.isTab) {
                abs(b.centerY - before.strip.centerY) <= max(before.strip.height, b.height)
            } else {
                c.clickable && isTabLike(c, screen)
            }
        }
        return (matches.firstOrNull { it.clickable } ?: matches.firstOrNull())?.id
    }

    // ---- Gesture ----

    /**
     * Strictly vertical swipe inside [bounds], clipped to [screen], avoiding
     * [avoid] (tab strip) and the top/bottom 15%. Scrolling down moves the finger up.
     */
    fun verticalSwipe(
        bounds: Bounds,
        direction: Direction,
        screen: Bounds? = null,
        avoid: Bounds? = null,
    ): VerticalSwipe? {
        var area = if (screen != null) bounds.intersect(screen) ?: return null else bounds
        if (avoid != null && area.intersect(avoid) != null) {
            area = if (avoid.centerY < area.centerY) {
                area.copy(top = max(area.top, avoid.bottom))
            } else {
                area.copy(bottom = min(area.bottom, avoid.top))
            }
        }
        if (area.width < 2 || area.height <= 0) return null
        val margin = (area.height * VERTICAL_MARGIN_FRACTION).toInt()
        val upper = area.top + margin
        val lower = area.bottom - margin
        if (lower - upper < MIN_SWIPE_PX) return null
        val x = area.left + area.width / 2f
        val (startY, endY) = when (direction) {
            Direction.DOWN -> lower to upper
            Direction.UP -> upper to lower
        }
        return VerticalSwipe(startX = x, startY = startY.toFloat(), endX = x, endY = endY.toFloat())
    }

    fun verticalSwipeFor(
        candidates: List<Candidate>,
        target: Bounds,
        direction: Direction,
        screen: Bounds? = null,
    ): VerticalSwipe? {
        val bounds = screen ?: screenBounds(candidates)
        val avoid = bounds?.let { tabStripBounds(candidates, it) }
        return verticalSwipe(target, direction, bounds, avoid)
    }

    fun diagnosticsLine(
        cls: String?,
        bounds: Bounds,
        direction: Direction,
        method: ScrollMethod,
    ): String =
        "scroll target cls=${cls ?: "?"} bounds=$bounds " +
            "direction=${direction.name.lowercase()} method=${method.logName} kind=${method.name.lowercase()}"

    // ---- Guarded execution ----

    /**
     * Select → scroll → verify the tab. On a tab change: restore the previous tab,
     * exclude that target for this screen and try the next candidate once.
     */
    suspend fun scrollWithTabGuard(
        direction: Direction,
        preferredId: Int? = null,
        memory: ExclusionMemory = ExclusionMemory(),
        maxRetries: Int = MAX_TAB_REVERT_RETRIES,
        readNodes: suspend () -> List<ScreenDistiller.DistilledNode>,
        scrollNode: suspend (nodeId: Int, down: Boolean) -> Pair<Boolean, ScrollMethod?>,
        clickNode: suspend (nodeId: Int) -> Boolean,
        settle: suspend () -> Unit = {},
        shouldAbort: () -> Boolean = { false },
        log: (String) -> Unit = {},
    ): GuardedScrollResult {
        var attempts = 0
        var reverted = false
        var preferred = preferredId
        val budget = maxRetries.coerceIn(0, MAX_TAB_REVERT_RETRIES) + 1

        fun failure(message: String, node: ScreenDistiller.DistilledNode? = null, method: ScrollMethod? = null) =
            GuardedScrollResult(false, node, method, attempts, reverted, message)

        while (attempts < budget) {
            if (shouldAbort()) return failure("scroll aborted")
            val nodes = readNodes()
            val candidates = fromDistilled(nodes)
            val tabBefore = captureTabFingerprint(candidates)
            val screenKey = "${nodes.firstOrNull()?.packageName.orEmpty()}|${tabBefore?.label.orEmpty()}"
            val selection = selectVerticalTarget(candidates, memory.excluded(screenKey), direction, preferred)
                ?: return failure(if (reverted) "scroll failed: tab changed" else "scroll failed: no scrollable node")
            val node = nodes.first { it.id == selection.id }
            val (scrollOk, method) = scrollNode(selection.id, direction == Direction.DOWN)
            attempts++
            if (!scrollOk) return failure("scroll failed", node, method)
            if (tabBefore == null) {
                return GuardedScrollResult(true, node, method, attempts, reverted, null)
            }
            settle()
            val after = fromDistilled(readNodes())
            val tabAfter = captureTabFingerprint(after)
            if (!tabChanged(tabBefore, tabAfter)) {
                return GuardedScrollResult(true, node, method, attempts, reverted, null)
            }
            memory.exclude(screenKey, selection.key)
            val restoreId = findTabRestoreTarget(after, tabBefore)
            val restored = restoreId != null && clickNode(restoreId)
            if (!restored) {
                log("scroll changed tab — revert failed")
                return failure("scroll failed: tab changed", node, method)
            }
            settle()
            reverted = true
            log(REVERTED_LOG)
            val now = captureTabFingerprint(fromDistilled(readNodes()))
            if (tabChanged(tabBefore, now)) {
                log("scroll changed tab — revert not confirmed")
                return failure("scroll failed: tab changed", node, method)
            }
            preferred = null
        }
        return failure("scroll failed: tab changed")
    }
}
