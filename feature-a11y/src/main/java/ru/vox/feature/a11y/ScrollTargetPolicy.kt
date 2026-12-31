package ru.vox.feature.a11y

/**
 * Pure policy for vertical scroll-without-node: pick the innermost vertical
 * list/scroll container, never a horizontal pager/tab strip; detect tab changes
 * after scroll; compute strictly vertical gesture geometry.
 *
 * Android [AccessibilityNodeInfo] I/O stays in [VoxAccessibilityService].
 */
object ScrollTargetPolicy {

    const val MAX_TAB_REVERT_RETRIES = 2
    const val VERTICAL_MARGIN_FRACTION = 0.15f
    const val GESTURE_DURATION_MS = 280L

    enum class Direction {
        DOWN,
        UP,
    }

    enum class ScrollMethod {
        ACTION_DIRECTIONAL,
        ACTION_FORWARD_BACKWARD,
        GESTURE,
    }

    data class ScrollActions(
        val down: Boolean = false,
        val up: Boolean = false,
        val left: Boolean = false,
        val right: Boolean = false,
        val forward: Boolean = false,
        val backward: Boolean = false,
    ) {
        val hasVertical: Boolean get() = down || up || forward || backward
        val hasHorizontal: Boolean get() = left || right
        val horizontalOnly: Boolean get() = hasHorizontal && !down && !up && !forward && !backward
    }

    data class Candidate(
        val id: Int,
        val cls: String? = null,
        val text: String? = null,
        val desc: String? = null,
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
        val actions: ScrollActions = ScrollActions(),
        val viewId: String? = null,
    ) {
        val width: Int
            get() {
                val l = left ?: return 0
                val r = right ?: return 0
                return (r - l).coerceAtLeast(0)
            }
        val height: Int
            get() {
                val t = top ?: return 0
                val b = bottom ?: return 0
                return (b - t).coerceAtLeast(0)
            }
        val area: Long get() = width.toLong() * height
        val simpleClass: String get() = cls?.substringAfterLast('.')?.trim().orEmpty()
        val label: String
            get() = (text?.takeIf { it.isNotBlank() } ?: desc?.takeIf { it.isNotBlank() }).orEmpty()
    }

    data class Selection(
        val id: Int,
        val cls: String?,
        val left: Int?,
        val top: Int?,
        val right: Int?,
        val bottom: Int?,
        val preferredMethod: ScrollMethod,
    )

    data class TabFingerprint(
        val selectedLabel: String?,
        val selectedNodeId: Int?,
        val selectedBoundsKey: String?,
        val titleLabel: String?,
    )

    data class VerticalSwipe(
        val startX: Float,
        val startY: Float,
        val endX: Float,
        val endY: Float,
        val durationMs: Long = GESTURE_DURATION_MS,
    )

    data class AttemptPlan(
        val selection: Selection?,
        val tabBefore: TabFingerprint?,
    )

    data class AttemptOutcome(
        val success: Boolean,
        val tabChanged: Boolean,
        val reverted: Boolean,
        val excludeNodeId: Int?,
        val method: ScrollMethod?,
        val message: String?,
    )

    private val VERTICAL_LIST_CLASSES = setOf(
        "RecyclerView",
        "ListView",
        "ScrollView",
        "NestedScrollView",
        "AbsListView",
        "GridView",
    )

    private val HORIZONTAL_PAGER_CLASSES = setOf(
        "ViewPager",
        "ViewPager2",
        "OriginalViewPager",
        "HorizontalScrollView",
        "TabLayout",
        "TabHost",
        "SlidingTabLayout",
        "PagerTabStrip",
        "PagerTitleStrip",
    )

    fun fromDistilled(node: ScreenDistiller.DistilledNode): Candidate =
        Candidate(
            id = node.id,
            viewId = node.viewId,
            cls = node.cls,
            text = node.text,
            desc = node.desc,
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
        if (candidate.simpleClass in HORIZONTAL_PAGER_CLASSES) return true
        if (candidate.simpleClass.contains("ViewPager", ignoreCase = true)) return true
        val id = candidate.viewId?.substringAfterLast('/')?.lowercase().orEmpty()
        if (id.contains("viewpager") || id.contains("view_pager") || id == "pager") return true
        if (candidate.actions.horizontalOnly) return true
        val rows = candidate.collectionRows
        val cols = candidate.collectionCols
        if (rows != null && cols != null && cols > rows && rows <= 1) return true
        // Thin wide strip near the top often is a tab row mistakenly marked scrollable.
        if (candidate.scrollable &&
            candidate.width > 0 &&
            candidate.height > 0 &&
            candidate.width >= candidate.height * 4 &&
            candidate.height <= 200
        ) {
            return true
        }
        return false
    }

    fun isVerticallyScrollableCandidate(candidate: Candidate): Boolean {
        if (!candidate.scrollable) return false
        if (candidate.area <= 0L) return false
        if (isHorizontalPagerOrStrip(candidate)) return false
        if (candidate.simpleClass in VERTICAL_LIST_CLASSES) return true
        if (candidate.collectionHierarchical) return true
        val rows = candidate.collectionRows
        if (rows != null && rows > 1) return true
        if (candidate.actions.down || candidate.actions.up) return true
        if (candidate.actions.horizontalOnly) return false
        // Unknown scrollable with taller-or-square aspect and forward/backward → accept.
        if (candidate.height >= candidate.width &&
            (candidate.actions.forward || candidate.actions.backward ||
                (!candidate.actions.hasHorizontal && !candidate.actions.hasVertical))
        ) {
            return true
        }
        // Wider than tall but list class already handled; reject remaining wide unknowns
        // that look like pagers without class hints.
        if (candidate.width > candidate.height * 2 &&
            candidate.simpleClass !in VERTICAL_LIST_CLASSES
        ) {
            return false
        }
        return candidate.actions.hasVertical ||
            (!candidate.actions.hasHorizontal && candidate.simpleClass.isNotEmpty())
    }

    /**
     * Ranks vertical candidates: innermost (does not fully contain another),
     * then list-class boost, then larger content area among innermost.
     */
    fun selectVerticalTarget(
        candidates: List<Candidate>,
        excludedIds: Set<Int> = emptySet(),
        direction: Direction = Direction.DOWN,
    ): Selection? {
        val vertical = candidates
            .asSequence()
            .filter { it.id !in excludedIds }
            .filter { isVerticallyScrollableCandidate(it) }
            .toList()
        if (vertical.isEmpty()) return null

        val innermost = vertical.filter { candidate ->
            vertical.none { other ->
                other.id != candidate.id && fullyContains(candidate, other)
            }
        }.ifEmpty { vertical }

        val best = innermost.maxWithOrNull(
            compareBy<Candidate> { listClassScore(it) }
                .thenBy { it.area },
        ) ?: return null

        return Selection(
            id = best.id,
            cls = best.cls,
            left = best.left,
            top = best.top,
            right = best.right,
            bottom = best.bottom,
            preferredMethod = preferredMethod(best, direction),
        )
    }

    fun preferredMethod(candidate: Candidate, direction: Direction): ScrollMethod {
        val hasDirectional = when (direction) {
            Direction.DOWN -> candidate.actions.down
            Direction.UP -> candidate.actions.up
        }
        if (hasDirectional) return ScrollMethod.ACTION_DIRECTIONAL
        val hasForwardBack = when (direction) {
            Direction.DOWN -> candidate.actions.forward ||
                (!candidate.actions.hasVertical && !candidate.actions.hasHorizontal)
            Direction.UP -> candidate.actions.backward ||
                (!candidate.actions.hasVertical && !candidate.actions.hasHorizontal)
        }
        if (hasForwardBack) return ScrollMethod.ACTION_FORWARD_BACKWARD
        return ScrollMethod.GESTURE
    }

    /**
     * Ordered action ids / kinds for the service to try. Unit-tested preference order.
     */
    fun actionPreferenceOrder(direction: Direction): List<ScrollMethod> = listOf(
        ScrollMethod.ACTION_DIRECTIONAL,
        ScrollMethod.ACTION_FORWARD_BACKWARD,
        ScrollMethod.GESTURE,
    )

    fun fullyContains(outer: Candidate, inner: Candidate): Boolean {
        val ol = outer.left ?: return false
        val ot = outer.top ?: return false
        val or = outer.right ?: return false
        val ob = outer.bottom ?: return false
        val il = inner.left ?: return false
        val it = inner.top ?: return false
        val ir = inner.right ?: return false
        val ib = inner.bottom ?: return false
        return ol <= il && ot <= it && or >= ir && ob >= ib
    }

    private fun listClassScore(candidate: Candidate): Int =
        when {
            candidate.simpleClass in VERTICAL_LIST_CLASSES -> 2
            candidate.collectionRows != null && candidate.collectionRows > 1 -> 1
            else -> 0
        }

    fun captureTabFingerprint(candidates: List<Candidate>): TabFingerprint? {
        val selectedTab = candidates.firstOrNull { looksLikeSelectedTab(it) }
        val title = candidates
            .asSequence()
            .filter { !it.scrollable && it.label.isNotBlank() }
            .filter { it.top != null && it.top < 280 }
            .filter { it.height in 1..160 }
            .maxByOrNull { it.width }
        if (selectedTab == null && title == null) return null
        return TabFingerprint(
            selectedLabel = selectedTab?.label?.takeIf { it.isNotBlank() },
            selectedNodeId = selectedTab?.id,
            selectedBoundsKey = selectedTab?.let { boundsKey(it) },
            titleLabel = title?.label?.takeIf { it.isNotBlank() },
        )
    }

    fun captureTabFingerprintFromDistilled(
        nodes: List<ScreenDistiller.DistilledNode>,
    ): TabFingerprint? = captureTabFingerprint(fromDistilled(nodes))

    fun tabChanged(before: TabFingerprint?, after: TabFingerprint?): Boolean {
        if (before == null) return false
        if (after == null) return true
        if (!labelsEqual(before.selectedLabel, after.selectedLabel)) return true
        if (!labelsEqual(before.selectedBoundsKey, after.selectedBoundsKey)) {
            // Bounds alone can shift slightly; only treat as change when label also
            // missing/differed above. If labels both null, bounds key change counts.
            if (before.selectedLabel.isNullOrBlank() && after.selectedLabel.isNullOrBlank()) {
                return true
            }
        }
        if (!before.titleLabel.isNullOrBlank() &&
            !after.titleLabel.isNullOrBlank() &&
            !labelsEqual(before.titleLabel, after.titleLabel)
        ) {
            return true
        }
        return false
    }

    fun findTabRestoreTarget(
        candidates: List<Candidate>,
        before: TabFingerprint,
    ): Int? {
        val label = before.selectedLabel?.takeIf { it.isNotBlank() } ?: return before.selectedNodeId
        val byLabel = candidates.firstOrNull {
            it.label.equals(label, ignoreCase = true) &&
                (it.selected != true) &&
                looksLikeTabControl(it)
        }
        if (byLabel != null) return byLabel.id
        return candidates.firstOrNull {
            it.label.equals(label, ignoreCase = true)
        }?.id ?: before.selectedNodeId
    }

    fun looksLikeSelectedTab(candidate: Candidate): Boolean {
        if (candidate.selected != true && candidate.checked != true) return false
        return looksLikeTabControl(candidate)
    }

    fun looksLikeTabControl(candidate: Candidate): Boolean {
        if (candidate.scrollable) return false
        if (candidate.label.isBlank()) return false
        // Tabs are usually short labels near the top or bottom chrome.
        val top = candidate.top ?: return candidate.label.length <= 40
        if (top < 360 || top > 2200) return candidate.label.length <= 40
        return candidate.simpleClass.contains("Tab", ignoreCase = true) ||
            candidate.label.length <= 24
    }

    /**
     * Strictly vertical swipe inside [bounds], avoiding top/bottom 15%.
     * Scroll-down (see lower content) swipes finger upward.
     */
    fun verticalSwipe(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        direction: Direction,
    ): VerticalSwipe? {
        if (right <= left || bottom <= top) return null
        val width = right - left
        val height = bottom - top
        if (width < 2 || height < 8) return null
        val margin = (height * VERTICAL_MARGIN_FRACTION).toInt().coerceAtLeast(1)
        if (height - 2 * margin < 4) return null
        val x = (left + right) / 2f
        val low = (top + margin).toFloat()
        val high = (bottom - margin).toFloat()
        // Finger moves opposite to content direction.
        val (startY, endY) = when (direction) {
            Direction.DOWN -> high to low
            Direction.UP -> low to high
        }
        return VerticalSwipe(
            startX = x,
            startY = startY,
            endX = x,
            endY = endY,
        )
    }

    fun evaluateAfterScroll(
        tabBefore: TabFingerprint?,
        tabAfter: TabFingerprint?,
        scrolledNodeId: Int,
        method: ScrollMethod,
        scrollOk: Boolean,
    ): AttemptOutcome {
        if (!scrollOk) {
            return AttemptOutcome(
                success = false,
                tabChanged = false,
                reverted = false,
                excludeNodeId = null,
                method = method,
                message = "scroll failed",
            )
        }
        if (tabChanged(tabBefore, tabAfter)) {
            return AttemptOutcome(
                success = false,
                tabChanged = true,
                reverted = false,
                excludeNodeId = scrolledNodeId,
                method = method,
                message = "scroll changed tab — reverted",
            )
        }
        return AttemptOutcome(
            success = true,
            tabChanged = false,
            reverted = false,
            excludeNodeId = null,
            method = method,
            message = null,
        )
    }

    fun diagnosticsLine(
        selection: Selection,
        direction: Direction,
        method: ScrollMethod,
    ): String {
        val bounds = "[${selection.left},${selection.top},${selection.right},${selection.bottom}]"
        return "scroll target id=${selection.id} cls=${selection.cls ?: "?"} " +
            "bounds=$bounds direction=${direction.name.lowercase()} method=${method.name.lowercase()}"
    }

    data class GuardedScrollResult(
        val ok: Boolean,
        val nodeId: Int?,
        val method: ScrollMethod?,
        val attempts: Int,
        val revertedTab: Boolean,
        val message: String?,
    )

    /**
     * Select → scroll → verify tab fingerprint; on tab change restore + exclude + retry
     * (bounded by [MAX_TAB_REVERT_RETRIES]).
     */
    suspend fun scrollWithTabGuard(
        direction: Direction,
        excludedIds: MutableSet<Int> = mutableSetOf(),
        maxRetries: Int = MAX_TAB_REVERT_RETRIES,
        readNodes: suspend () -> List<ScreenDistiller.DistilledNode>,
        scrollNode: suspend (nodeId: Int, down: Boolean) -> Pair<Boolean, ScrollMethod?>,
        clickNode: suspend (nodeId: Int) -> Boolean,
        settle: suspend () -> Unit = {},
        log: (String) -> Unit = {},
    ): GuardedScrollResult {
        var attempts = 0
        var lastMessage: String? = null
        var anyRevert = false
        val down = direction == Direction.DOWN
        val budget = maxRetries.coerceAtLeast(0) + 1

        while (attempts < budget) {
            val nodes = readNodes()
            val candidates = fromDistilled(nodes)
            val tabBefore = captureTabFingerprint(candidates)
            val selection = selectVerticalTarget(candidates, excludedIds, direction)
            if (selection == null) {
                return GuardedScrollResult(
                    ok = false,
                    nodeId = null,
                    method = null,
                    attempts = attempts,
                    revertedTab = anyRevert,
                    message = lastMessage ?: "scroll failed: no scrollable node",
                )
            }
            log(diagnosticsLine(selection, direction, selection.preferredMethod))
            val (scrollOk, method) = scrollNode(selection.id, down)
            attempts++
            settle()
            val afterNodes = readNodes()
            val tabAfter = captureTabFingerprint(fromDistilled(afterNodes))
            val outcome = evaluateAfterScroll(
                tabBefore = tabBefore,
                tabAfter = tabAfter,
                scrolledNodeId = selection.id,
                method = method ?: selection.preferredMethod,
                scrollOk = scrollOk,
            )
            if (outcome.success) {
                return GuardedScrollResult(
                    ok = true,
                    nodeId = selection.id,
                    method = outcome.method,
                    attempts = attempts,
                    revertedTab = anyRevert,
                    message = null,
                )
            }
            if (outcome.tabChanged) {
                anyRevert = true
                lastMessage = outcome.message
                val restoreId = tabBefore?.let { findTabRestoreTarget(fromDistilled(afterNodes), it) }
                if (restoreId != null) {
                    clickNode(restoreId)
                    settle()
                }
                log(outcome.message ?: "scroll changed tab — reverted")
                excludedIds += selection.id
                continue
            }
            return GuardedScrollResult(
                ok = false,
                nodeId = selection.id,
                method = outcome.method,
                attempts = attempts,
                revertedTab = anyRevert,
                message = outcome.message ?: "scroll failed",
            )
        }
        return GuardedScrollResult(
            ok = false,
            nodeId = null,
            method = null,
            attempts = attempts,
            revertedTab = anyRevert,
            message = lastMessage ?: "scroll failed: tab changed",
        )
    }

    private fun boundsKey(candidate: Candidate): String? {
        val l = candidate.left ?: return null
        val t = candidate.top ?: return null
        val r = candidate.right ?: return null
        val b = candidate.bottom ?: return null
        return "$l,$t,$r,$b"
    }

    private fun labelsEqual(a: String?, b: String?): Boolean {
        if (a.isNullOrBlank() && b.isNullOrBlank()) return true
        if (a.isNullOrBlank() || b.isNullOrBlank()) return false
        return a.equals(b, ignoreCase = true)
    }
}
