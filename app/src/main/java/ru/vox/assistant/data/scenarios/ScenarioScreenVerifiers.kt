package ru.vox.assistant.data.scenarios

import java.util.Locale
import kotlin.math.abs
import ru.vox.feature.a11y.AlarmGoalVerifier
import ru.vox.feature.a11y.ClickOcclusionPolicy
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode
import ru.vox.feature.a11y.ToggleSetPolicy

/** Pure screen matching and verification for builtin scenarios. */
object ScenarioScreenVerifiers {

    enum class ClockTab(val labels: Set<String>) {
        ALARM(setOf("будильник", "будильники", "alarm", "alarms")),
        // Avoid bare "clock" — it matches unrelated labels on Xiaomi.
        WORLD(setOf("мировые часы", "мировое время", "world clock", "world clocks")),
        STOPWATCH(setOf("секундомер", "stopwatch")),
        TIMER(setOf("таймер", "таймеры", "timer", "timers")),
    }

    enum class RunState { IDLE, RUNNING, PAUSED, UNKNOWN }

    data class Check(val passed: Boolean, val detail: String)

    fun norm(raw: String?): String =
        raw.orEmpty().trim().lowercase(Locale.ROOT).replace('ё', 'е')

    fun labels(node: DistilledNode): List<String> =
        listOf(norm(node.text), norm(node.desc)).filter { it.isNotEmpty() }.distinct()

    fun label(node: DistilledNode): String = labels(node).firstOrNull().orEmpty()

    fun hay(node: DistilledNode): String = labels(node).joinToString(" ")

    fun viewId(node: DistilledNode): String = norm(node.viewId)

    fun findExact(nodes: List<DistilledNode>, words: Set<String>): DistilledNode? {
        val hits = nodes.filter { n -> labels(n).any { it in words } }
        return hits.firstOrNull { it.clickable } ?: hits.firstOrNull()
    }

    fun findContains(nodes: List<DistilledNode>, words: Collection<String>): DistilledNode? {
        val hits = nodes.filter { n -> !n.editable && labels(n).any { l -> words.any { l.contains(it) } } }
        return hits.firstOrNull { it.clickable } ?: hits.firstOrNull()
    }

    fun findById(nodes: List<DistilledNode>, ids: Collection<String>): DistilledNode? =
        nodes.firstOrNull { n -> viewId(n).let { v -> v.isNotEmpty() && ids.any { v.contains(it) } } }

    fun control(
        nodes: List<DistilledNode>,
        words: Set<String>,
        ids: Collection<String> = emptyList(),
    ): DistilledNode? = findExact(nodes, words) ?: findById(nodes, ids)

    // ---- Safety ----

    /** Controls a builtin scenario must never press. */
    fun isForbidden(node: DistilledNode): Boolean {
        val h = hay(node)
        val id = viewId(node)
        if (FORBIDDEN_WORDS.any { word -> containsWord(h, word) }) return true
        return FORBIDDEN_IDS.any { id.contains(it) }
    }

    fun isDeleteControl(node: DistilledNode): Boolean {
        val h = hay(node)
        val id = viewId(node)
        return DELETE_WORDS.any { h.contains(it) } || DELETE_IDS.any { id.contains(it) }
    }

    private fun containsWord(haystack: String, word: String): Boolean {
        var from = haystack.indexOf(word)
        while (from >= 0) {
            val before = haystack.getOrNull(from - 1)
            val after = haystack.getOrNull(from + word.length)
            if ((before == null || !before.isLetter()) && (after == null || !after.isLetter())) return true
            from = haystack.indexOf(word, from + 1)
        }
        return false
    }

    // ---- Clock ----

    /** Label without the state suffix distilled nodes append ("Будильник · выбрано"). */
    fun tabHead(label: String): String =
        label.substringBefore(" · ").substringBefore(',').substringBefore('\n').trim()

    fun clockTab(nodes: List<DistilledNode>, tab: ClockTab): DistilledNode? {
        var hits = nodes.filter { n -> isClockTabLabel(n, tab) }
        if (hits.isEmpty() && tab == ClockTab.WORLD) {
            val strip = nodes.filter { n -> ClockTab.entries.any { it != tab && isClockTabLabel(n, it) } }
            hits = nodes.filter { n ->
                !ToggleSetPolicy.isToggleLike(n) && labels(n).any { tabHead(it) in setOf("clock", "часы") } &&
                    strip.any { sameRow(it, n) }
            }
        }
        if (hits.isEmpty()) {
            return if (tab == ClockTab.ALARM) AlarmGoalVerifier.alarmTab(nodes) else null
        }
        // The tab strip is the row holding the other clock tabs.
        val others = ClockTab.entries.filter { it != tab }.flatMap { t -> nodes.filter { isClockTabLabel(it, t) } }
        val strip = hits.filter { h -> others.any { o -> sameRow(o, h) } }
        val pool = strip.ifEmpty { hits }
        val bottom = pool.maxOfOrNull { it.bottom ?: 0 } ?: 0
        val ranked = pool.filter { (it.bottom ?: 0) >= bottom - 120 }.ifEmpty { pool }
        return ranked.firstOrNull { isTabSelected(it) }
            ?: ranked.firstOrNull { it.clickable }
            ?: ranked.first()
    }

    fun isClockTabLabel(n: DistilledNode, tab: ClockTab): Boolean {
        if (ToggleSetPolicy.isToggleLike(n) || ToggleSetPolicy.extractTime(n.row) != null) return false
        val cls = norm(n.cls)
        if (cls.contains("viewpager") || cls.contains("view_pager") || n.scrollable) return false
        return labels(n).any { tabHead(it) in tab.labels }
    }

    fun isTabSelected(node: DistilledNode): Boolean {
        if (node.selected == true || node.checked == true) return true
        return labels(node).any { l ->
            val state = l.substringAfter(" · ", "").ifEmpty { l.substringAfter(',', "") }.trim()
            state.isNotEmpty() && !state.startsWith("не ") && !state.startsWith("not ") &&
                !state.startsWith("unselected") &&
                (state.startsWith("выбран") || state.startsWith("selected") || state.startsWith("активн"))
        }
    }

    /**
     * True when the screen content belongs to [tab].
     * Content-only matches use evidence unique to that page — never shared
     * pause/cancel/zero-readout controls that also appear on other Clock tabs.
     */
    fun clockPageShows(nodes: List<DistilledNode>, tab: ClockTab): Boolean {
        val target = clockTab(nodes, tab)
        if (target != null && isTabSelected(target)) return true
        if (ClockTab.entries.any { it != tab && clockTab(nodes, it)?.let(::isTabSelected) == true }) return false
        val height = nodes.maxOfOrNull { it.bottom ?: 0 } ?: 0
        val header = nodes.any { n ->
            n.id != target?.id && isClockTabLabel(n, tab) && height > 0 && (n.top ?: height) < height / 4
        }
        if (header) return true
        return when (tab) {
            ClockTab.ALARM -> alarmTimes(nodes).isNotEmpty() &&
                !hasStopwatchUnique(nodes) && !hasTimerDurationUi(nodes)
            ClockTab.TIMER -> hasTimerDurationUi(nodes) && saveControl(nodes) == null
            ClockTab.STOPWATCH -> hasStopwatchUnique(nodes)
            ClockTab.WORLD -> nodes.any { n ->
                viewId(n).contains("world") || viewId(n).contains("city")
            } && alarmTimes(nodes).isEmpty()
        }
    }

    /** Stopwatch-only chrome: lap / stopwatch view ids or «круг»/«lap» labels. */
    fun hasStopwatchUnique(nodes: List<DistilledNode>): Boolean =
        nodes.any { n ->
            viewId(n).contains("stopwatch") || viewId(n).contains("lap") ||
                labels(n).any { it == "круг" || it == "lap" }
        }

    fun formatTime(minutes: Int): String {
        val m = ((minutes % 1440) + 1440) % 1440
        return String.format(Locale.US, "%02d:%02d", m / 60, m % 60)
    }

    fun parseTime(hhmm: String): Int? {
        val t = ToggleSetPolicy.normalizeTime(hhmm) ?: return null
        val parts = t.split(':')
        val h = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val m = parts.getOrNull(1)?.toIntOrNull() ?: return null
        return h * 60 + m
    }

    fun alarmTimes(nodes: List<DistilledNode>): Set<String> =
        nodes.filter { ToggleSetPolicy.isToggleLike(it) }.mapNotNull { ToggleSetPolicy.timeOf(it) }.toSet()

    /** First free minute at or after [start] whose edit target is also free. */
    fun freeAlarmTime(start: Int, taken: Set<String>): Int? {
        for (offset in 0 until 120) {
            val candidate = start + offset
            val edited = candidate + BuiltinScenarioPacks.ALARM_EDIT_SHIFT_MINUTES
            if (formatTime(candidate) !in taken && formatTime(edited) !in taken) return candidate
        }
        return null
    }

    fun hasLabel(nodes: List<DistilledNode>, label: String): Boolean {
        val needle = norm(label)
        return nodes.any { n -> hay(n).contains(needle) || norm(n.row).contains(needle) }
    }

    /** Alarm switches carrying exactly this time and label. */
    // HyperOS renders the schedule and label as "schedule | label".
    // Keep the entire suffix so additional user text cannot match the test label.
    fun matchesAlarmLabel(node: DistilledNode, label: String): Boolean {
        val expected = norm(label)
        if (expected.isEmpty()) return false
        return (labels(node) + norm(node.row)).any {
            it == expected ||
                ('|' in it && it.substringAfter('|').trim() == expected) ||
                // Editor field / "Метка" row may show only the typed value.
                (node.editable && it == expected)
        }
    }

    fun hasAlarmLabel(nodes: List<DistilledNode>, label: String): Boolean =
        nodes.any { matchesAlarmLabel(it, label) } ||
            nodes.any { n -> n.editable && norm(n.text) == norm(label) }

    /**
     * Cards that appeared after [before] at [time], optionally requiring [label].
     * Used when create left an unlabeled (or mis-labelled) alarm.
     */
    fun newAlarmCards(
        nodes: List<DistilledNode>,
        before: Set<String>,
        time: String,
        label: String? = null,
    ): List<AlarmCard> {
        val wanted = ToggleSetPolicy.normalizeTime(time) ?: return emptyList()
        val after = alarmFingerprints(nodes)
        val added = after - before
        val atTime = added.filter { it.substringBefore('|') == wanted }
        if (atTime.size != 1) return emptyList()
        val key = atTime.single()
        val keyLabel = key.substringAfter('|', "")
        if (!label.isNullOrBlank() && keyLabel.isNotEmpty() && norm(keyLabel) != norm(label)) {
            return emptyList()
        }
        return if (keyLabel.isNotEmpty()) {
            alarmCards(nodes, keyLabel, wanted)
        } else {
            unlabeledAlarmCards(nodes, wanted)
        }
    }

    /** Alarm cards at [time] whose subtitle has no custom label. */
    fun unlabeledAlarmCards(nodes: List<DistilledNode>, time: String): List<AlarmCard> {
        val wanted = ToggleSetPolicy.normalizeTime(time) ?: return emptyList()
        val usable = nodes.filter { n ->
            !n.editable && !n.scrollable && !ClickOcclusionPolicy.isNavigationTab(n) &&
                !ClickOcclusionPolicy.looksLikeFab(n) && !isDeleteControl(n) &&
                ClockTab.entries.none { isClockTabLabel(n, it) }
        }
        val switches = usable.filter {
            ToggleSetPolicy.isToggleLike(it) && ToggleSetPolicy.timeOf(it) == wanted
        }
        val cards = mutableListOf<AlarmCard>()
        for (sw in switches) {
            val members = cardMembers(usable, sw)
            val labelled = members.any { matchesAlarmLabel(it, BuiltinScenarioPacks.VOX_TEST_LABEL) } ||
                members.any { customAlarmLabelOf(it) != null }
            if (labelled) continue
            val bodies = members.filter { !ToggleSetPolicy.isToggleLike(it) && it.checked == null }
            val body = bodies.firstOrNull { it.clickable } ?: bodies.firstOrNull() ?: sw
            cards += AlarmCard(body, wanted, members)
        }
        return cards
    }

    fun alarmMatches(nodes: List<DistilledNode>, time: String, label: String): List<DistilledNode> {
        val direct = ToggleSetPolicy.togglesForTime(nodes, time, label).filter { matchesAlarmLabel(it, label) }
        if (direct.isNotEmpty()) return direct
        val normalized = ToggleSetPolicy.normalizeTime(time) ?: return emptyList()
        return nodes.filter { !ToggleSetPolicy.isToggleLike(it) && matchesAlarmLabel(it, label) }
            .mapNotNull { ToggleSetPolicy.switchInSameRow(it, nodes) }
            .filter { sw ->
                val swTime = ToggleSetPolicy.timeOf(sw) ?: timeNear(sw, nodes)
                swTime == normalized
            }
            .distinctBy { it.id }
    }

    private fun timeNear(sw: DistilledNode, nodes: List<DistilledNode>): String? =
        nodes.firstOrNull { n ->
            !ToggleSetPolicy.isToggleLike(n) && ToggleSetPolicy.extractTime(n.text) != null &&
                ToggleSetPolicy.switchInSameRow(n, nodes)?.id == sw.id
        }?.let { ToggleSetPolicy.extractTime(it.text) }

    /** Non-switch node of the alarm row used to open its editor. */
    fun alarmRowBody(nodes: List<DistilledNode>, sw: DistilledNode, time: String, label: String): DistilledNode? {
        val normalized = ToggleSetPolicy.normalizeTime(time)
        val candidates = nodes.filter { n ->
            n.id != sw.id && !ToggleSetPolicy.isToggleLike(n) && !ClickOcclusionPolicy.isNavigationTab(n) &&
                !ClickOcclusionPolicy.looksLikeFab(n) && !n.scrollable &&
                (matchesAlarmLabel(n, label) || ToggleSetPolicy.extractTime(n.text) == normalized) &&
                ToggleSetPolicy.switchInSameRow(n, nodes)?.id == sw.id
        }
        return candidates.firstOrNull { it.clickable }
            ?: candidates.firstOrNull { matchesAlarmLabel(it, label) }
            ?: candidates.firstOrNull()
    }

    /** One alarm card identified by its label and time. */
    data class AlarmCard(val body: DistilledNode, val time: String?, val members: List<DistilledNode>)

    fun cardKey(n: DistilledNode): String = hay(n) + " " + norm(n.row)

    /**
     * Alarm cards carrying [label] (and [time] when given). Cards are matched by
     * content only, never by list position.
     */
    fun alarmCards(nodes: List<DistilledNode>, label: String, time: String? = null): List<AlarmCard> {
        if (label.isBlank()) return emptyList()
        val wanted = time?.let { ToggleSetPolicy.normalizeTime(it) ?: return emptyList() }
        val usable = nodes.filter { n ->
            !n.editable && !n.scrollable && !ClickOcclusionPolicy.isNavigationTab(n) &&
                !ClickOcclusionPolicy.looksLikeFab(n) && !isDeleteControl(n) &&
                ClockTab.entries.none { isClockTabLabel(n, it) }
        }
        val anchors = usable.filter { matchesAlarmLabel(it, label) }.sortedBy { it.top ?: 0 }
        val cards = mutableListOf<AlarmCard>()
        for (anchor in anchors) {
            if (cards.any { c -> c.members.any { it.id == anchor.id } }) continue
            val members = cardMembers(usable, anchor)
            val cardTime = ToggleSetPolicy.timeOf(anchor) ?: members.firstNotNullOfOrNull { ToggleSetPolicy.timeOf(it) }
            val bodies = members.filter { !ToggleSetPolicy.isToggleLike(it) && it.checked == null }
            val body = bodies.filter { it.clickable && matchesAlarmLabel(it, label) }.maxByOrNull(::area)
                ?: bodies.filter { it.clickable }.maxByOrNull(::area)
                ?: bodies.firstOrNull { matchesAlarmLabel(it, label) }
                ?: bodies.firstOrNull()
                ?: continue
            cards += AlarmCard(body, cardTime, members)
        }
        return if (wanted == null) cards else cards.filter { it.time == wanted }
    }

    /** Nodes that belong to the same card as [anchor]. */
    fun cardMembers(nodes: List<DistilledNode>, anchor: DistilledNode): List<DistilledNode> {
        val top = anchor.top ?: return listOf(anchor)
        val bottom = anchor.bottom ?: return listOf(anchor)
        val screenH = nodes.maxOfOrNull { it.bottom ?: 0 } ?: 0
        val container = nodes.filter { n ->
            n.id != anchor.id && contains(n, anchor) && screenH > 0 && height(n) < screenH / 3 &&
                nodes.count { c -> contains(n, c) && ToggleSetPolicy.isToggleLike(c) } <= 1
        }.maxByOrNull(::area)
        val band = if (container != null) {
            nodes.filter { it.id == container.id || contains(container, it) }
        } else {
            val h = (bottom - top).coerceAtLeast(1)
            nodes.filter { n ->
                val nt = n.top ?: return@filter false
                val nb = n.bottom ?: return@filter false
                val mid = (nt + nb) / 2
                mid in (top - h * 2)..(bottom + h) && height(n) <= maxOf(h * 4, 400)
            }
        }
        val time = ToggleSetPolicy.timeOf(anchor) ?: band
            .filter { ToggleSetPolicy.timeOf(it) != null }
            .minByOrNull { abs((it.top ?: 0) - top) }
            ?.let { ToggleSetPolicy.timeOf(it) }
        val own = (listOf(anchor) + band).distinctBy { it.id }.filter { n ->
            val t = ToggleSetPolicy.timeOf(n)
            t == null || time == null || t == time
        }
        // Two cards with the same time: keep only the nearest switch.
        val switches = own.filter { ToggleSetPolicy.isToggleLike(it) }
        if (switches.size <= 1) return own
        val nearest = switches.minBy { abs((it.top ?: 0) - top) }
        val limit = switches.filter { it.id != nearest.id }.minOf { abs((it.top ?: 0) - (nearest.top ?: 0)) } / 2
        return own.filter { n ->
            n.id == anchor.id || abs((n.top ?: 0) - (nearest.top ?: 0)) < limit
        }
    }

    fun contains(outer: DistilledNode, inner: DistilledNode): Boolean {
        val ol = outer.left ?: return false
        val ot = outer.top ?: return false
        val or = outer.right ?: return false
        val ob = outer.bottom ?: return false
        val il = inner.left ?: return false
        val it = inner.top ?: return false
        val ir = inner.right ?: return false
        val ib = inner.bottom ?: return false
        return il >= ol && ir <= or && it >= ot && ib <= ob
    }

    fun height(n: DistilledNode): Int = ((n.bottom ?: 0) - (n.top ?: 0)).coerceAtLeast(0)
    fun width(n: DistilledNode): Int = ((n.right ?: 0) - (n.left ?: 0)).coerceAtLeast(0)
    fun area(n: DistilledNode): Long = width(n).toLong() * height(n)

    fun verifyAlarm(nodes: List<DistilledNode>, time: String, label: String, desired: Boolean): Check {
        val matches = alarmMatches(nodes, time, label)
        if (matches.isEmpty()) return Check(false, "alarm_not_found")
        if (matches.size > 1) return Check(false, "alarm_ambiguous")
        val v = AlarmGoalVerifier.verify(nodes, AlarmGoalVerifier.Goal(time, desired, subtitle = label))
        if (v.found) {
            if (v.ambiguous) return Check(false, "alarm_ambiguous")
            return Check(v.passed, if (v.passed) "alarm_ok" else "alarm_state_mismatch")
        }
        val checked = ToggleSetPolicy.resolveChecked(matches.single())
        return Check(checked == desired, if (checked == desired) "alarm_ok" else "alarm_state_mismatch")
    }

    fun pickers(nodes: List<DistilledNode>): List<DistilledNode> =
        nodes.filter { n ->
            val cls = norm(n.cls)
            val id = viewId(n)
            cls.contains("numberpicker") || cls.contains("wheel") ||
                (cls.contains("picker") && !cls.contains("timepicker") && !cls.contains("datepicker")) ||
                (n.scrollable && (id.contains("hour") || id.contains("minute")))
        }.sortedBy { it.left ?: 0 }

    fun looksLikeAlarmEditor(nodes: List<DistilledNode>): Boolean {
        if (pickers(nodes).isNotEmpty()) return true
        if (nodes.any { norm(it.cls).contains("timepicker") || viewId(it).contains("timepicker") }) return true
        return findExact(nodes, EDITOR_TITLES) != null
    }

    fun saveControl(nodes: List<DistilledNode>): DistilledNode? =
        headControl(nodes, SAVE_WORDS, SAVE_IDS)

    fun cancelControl(nodes: List<DistilledNode>): DistilledNode? =
        control(nodes, CANCEL_WORDS, listOf("cancel", "button2"))

    fun deleteControl(nodes: List<DistilledNode>): DistilledNode? {
        val hits = nodes.filter { n ->
            isDeleteControl(n) && !n.editable && labels(n).none { it.contains("все") || it.contains("all") }
        }
        return hits.firstOrNull { it.clickable } ?: hits.firstOrNull()
    }

    fun confirmDeleteControl(nodes: List<DistilledNode>): DistilledNode? =
        deleteControl(nodes) ?: findExact(nodes, setOf("ок", "ok", "да", "yes"))

    fun minutePicker(nodes: List<DistilledNode>): DistilledNode? {
        val all = pickers(nodes)
        all.firstOrNull { n ->
            val key = viewId(n) + " " + hay(n)
            key.contains("minute") || key.contains("мин") || key.contains("min")
        }?.let { return it }
        return if (all.size in 2..3) all[1] else null
    }

    /** Numeric value currently shown by [picker]. */
    fun pickerValue(picker: DistilledNode, nodes: List<DistilledNode>): Int? {
        numberIn(picker)?.let { return it }
        val l = picker.left ?: return null
        val t = picker.top ?: return null
        val r = picker.right ?: return null
        val b = picker.bottom ?: return null
        val mid = (t + b) / 2
        return nodes.filter { n ->
            n.id != picker.id && numberIn(n) != null && n.left != null && n.top != null &&
                n.right != null && n.bottom != null &&
                (n.left!! + n.right!!) / 2 in l..r && (n.top!! + n.bottom!!) / 2 in t..b
        }.minByOrNull { abs((it.top!! + it.bottom!!) / 2 - mid) }?.let(::numberIn)
    }

    private fun numberIn(node: DistilledNode): Int? {
        for (l in labels(node)) {
            NUMBER.find(l)?.let { return it.value.toIntOrNull() }
        }
        return null
    }

    fun hourPicker(nodes: List<DistilledNode>): DistilledNode? {
        val all = pickers(nodes)
        all.firstOrNull { n ->
            val key = viewId(n) + " " + hay(n)
            key.contains("hour") || key.contains("час")
        }?.let { return it }
        return if (all.size in 2..3) all[0] else null
    }

    fun startControl(nodes: List<DistilledNode>): DistilledNode? {
        val labelled = nodes.filter { n ->
            !isForbidden(n) && labels(n).any { l ->
                val h = tabHead(l)
                h in START_WORDS || START_PREFIXES.any { h.startsWith("$it ") }
            }
        }
        (labelled.firstOrNull { it.clickable } ?: labelled.firstOrNull())?.let { return it }
        findById(nodes, listOf("start", "btn_play", "play"))?.let { return it }
        if (pauseControl(nodes) != null) return null
        return roundButton(nodes)
    }

    /** Xiaomi's large round, often unlabeled, start / pause button. */
    fun roundButton(nodes: List<DistilledNode>): DistilledNode? {
        val height = nodes.maxOfOrNull { it.bottom ?: 0 } ?: 0
        if (height <= 0) return null
        val hits = nodes.filter { n ->
            val cls = norm(n.cls)
            val id = viewId(n)
            val h = (n.bottom ?: 0) - (n.top ?: 0)
            n.clickable && !isForbidden(n) && !isDeleteControl(n) && !ToggleSetPolicy.isToggleLike(n) &&
                !ClickOcclusionPolicy.isNavigationTab(n) && looksLikeRoundButton(n) &&
                (n.top ?: 0) > height / 2 && h >= 120 &&
                (cls.contains("button") || cls.contains("image") || id.contains("btn") ||
                    id.contains("button") || id.contains("fab") || id.contains("center")) &&
                labels(n).none { l -> tabHead(l) in RESET_WORDS || tabHead(l) in PAUSE_WORDS || l == "круг" || l == "lap" } &&
                !id.contains("reset") && !id.contains("lap") && !id.contains("pause")
        }
        return hits.maxByOrNull { (it.right ?: 0) - (it.left ?: 0) }
    }

    private fun looksLikeRoundButton(node: DistilledNode): Boolean {
        val w = ((node.right ?: 0) - (node.left ?: 0)).coerceAtLeast(0)
        val h = ((node.bottom ?: 0) - (node.top ?: 0)).coerceAtLeast(0)
        if (w < 80 || h < 80) return false
        return abs(w - h) <= maxOf(w, h) / 3
    }

    fun timerPreset(nodes: List<DistilledNode>): DistilledNode? =
        nodes.firstOrNull { n ->
            n.clickable && !isForbidden(n) && labels(n).any { TIMER_PRESET.matches(tabHead(it)) }
        }

    /** True when every timer wheel reads zero. */
    fun timerIsZero(nodes: List<DistilledNode>): Boolean {
        val wheels = pickers(nodes)
        if (wheels.isEmpty()) return false
        val values = wheels.map { pickerValue(it, nodes) }
        return values.all { it == 0 }
    }

    fun pauseControl(nodes: List<DistilledNode>): DistilledNode? =
        headControl(nodes, PAUSE_WORDS, listOf("pause"))

    fun resetControl(nodes: List<DistilledNode>): DistilledNode? =
        headControl(nodes, RESET_WORDS, listOf("reset", "cancel", "btn_cancel", "delete"))

    /** Cancel / dismiss of an active timer or stopwatch (not a pause). */
    fun cancelControlClock(nodes: List<DistilledNode>): DistilledNode? =
        headControl(nodes, CANCEL_CLOCK_WORDS, listOf("cancel", "btn_cancel", "delete", "stop"))
            ?: resetControl(nodes)

    private fun headControl(nodes: List<DistilledNode>, words: Set<String>, ids: List<String>): DistilledNode? {
        val hits = nodes.filter { n ->
            labels(n).any { l ->
                val h = tabHead(l)
                h in words || words.any { w -> h.startsWith(w) && h.length <= w.length + 12 }
            }
        }
        return hits.firstOrNull { it.clickable } ?: hits.firstOrNull() ?: findById(nodes, ids)
    }

    /** Duration picker or presets that mark a fresh timer page. */
    fun hasTimerDurationUi(nodes: List<DistilledNode>): Boolean =
        pickers(nodes).isNotEmpty() || timerPreset(nodes) != null

    /**
     * RUNNING = pause visible; PAUSED = resume/start + cancel/reset without pause;
     * IDLE = duration UI, start alone, or positive zero readout with no pause/reset;
     * otherwise UNKNOWN. Paused must never classify as idle.
     */
    fun runState(nodes: List<DistilledNode>): RunState {
        val pause = pauseControl(nodes)
        val start = startControl(nodes)
        val cancel = cancelControlClock(nodes)
        return when {
            pause != null -> RunState.RUNNING
            start != null && cancel != null -> RunState.PAUSED
            cancel != null && !hasTimerDurationUi(nodes) -> RunState.UNKNOWN
            hasTimerDurationUi(nodes) -> RunState.IDLE
            start != null -> RunState.IDLE
            // Positive stopwatch/timer idle: zero time readout and no active controls.
            isTimeZeroReadout(nodes) -> RunState.IDLE
            else -> RunState.UNKNOWN
        }
    }

    /**
     * Positive stopwatch idle only: a visible zero readout, or a labelled idle
     * start control on a confirmed stopwatch page, with no pause/reset/cancel.
     * Blank / loading / unrecognised screens (no readout and no start) are NOT idle.
     */
    fun isPositiveStopwatchIdle(nodes: List<DistilledNode>): Boolean {
        if (pauseControl(nodes) != null) return false
        val cancel = cancelControlClock(nodes)
        if (cancel != null) return false
        // Timer picker zeroes are not a stopwatch readout.
        if (hasTimerDurationUi(nodes)) return false
        if (isTimeZeroReadout(nodes)) return true
        val start = labelledStartControl(nodes) ?: return false
        // Round unlabeled buttons are not positive idle evidence.
        if (labels(start).isEmpty()) return false
        return hasStopwatchUnique(nodes) ||
            (clockTab(nodes, ClockTab.STOPWATCH)?.let(::isTabSelected) == true)
    }

    /** Zero time readout (00:00 / 0:00.00), excluding NumberPicker wheels. */
    fun isTimeZeroReadout(nodes: List<DistilledNode>): Boolean {
        val texts = nodes.mapNotNull { n ->
            if (norm(n.cls).contains("numberpicker") || viewId(n).let {
                    it.contains("hour") || it.contains("minute") || it.contains("second")
                }
            ) {
                return@mapNotNull null
            }
            label(n).takeIf { t -> READOUT_ZERO.containsMatchIn(t) && (':' in t || '.' in t || t in setOf("0", "00")) }
        }
        return texts.isNotEmpty() && texts.all {
            READOUT_ZERO.matches(it) || it in setOf("0", "00", "0:00", "00:00")
        }
    }

    /** Start / resume labelled explicitly — never an unlabeled round control alone. */
    fun labelledStartControl(nodes: List<DistilledNode>): DistilledNode? {
        val labelled = nodes.filter { n ->
            !isForbidden(n) && labels(n).any { l ->
                val h = tabHead(l)
                h in START_WORDS || START_PREFIXES.any { h.startsWith("$it ") }
            }
        }
        (labelled.firstOrNull { it.clickable } ?: labelled.firstOrNull())?.let { return it }
        return findById(nodes, listOf("start", "btn_play", "play"))
    }

    fun verifyRunning(nodes: List<DistilledNode>, running: Boolean): Check {
        val state = runState(nodes)
        val passed = if (running) {
            state == RunState.RUNNING
        } else {
            state == RunState.IDLE
        }
        return Check(passed, "clock_${state.name.lowercase(Locale.ROOT)}")
    }

    /** Zero stopwatch / timer readout (00:00, 0:00.00, …). */
    fun isZeroReadout(nodes: List<DistilledNode>): Boolean {
        val texts = nodes.mapNotNull { label(it).takeIf { t -> READOUT_ZERO.containsMatchIn(t) } }
        return texts.isNotEmpty() && texts.all { READOUT_ZERO.matches(it) || it in setOf("0", "00", "0:00", "00:00") }
    }

    /** Fingerprint of one alarm card for pre/post create diffs. */
    fun alarmFingerprint(time: String?, label: String?): String {
        val t = time?.let { ToggleSetPolicy.normalizeTime(it) }.orEmpty()
        val l = norm(label)
        return "$t|$l"
    }

    /** All alarm cards on screen as time|label fingerprints (blank label allowed). */
    fun alarmFingerprints(nodes: List<DistilledNode>): Set<String> {
        val usable = nodes.filter { n ->
            !n.editable && !n.scrollable && !ClickOcclusionPolicy.isNavigationTab(n) &&
                !ClickOcclusionPolicy.looksLikeFab(n) && !isDeleteControl(n) &&
                ClockTab.entries.none { isClockTabLabel(n, it) }
        }
        val out = linkedSetOf<String>()
        val switches = usable.filter { ToggleSetPolicy.isToggleLike(it) && ToggleSetPolicy.timeOf(it) != null }
        for (sw in switches) {
            val time = ToggleSetPolicy.timeOf(sw) ?: continue
            val members = cardMembers(usable, sw)
            val lbl = members.firstNotNullOfOrNull { n -> customAlarmLabelOf(n) }.orEmpty()
            out += alarmFingerprint(time, lbl)
        }
        return out
    }

    /** Custom label after «|», ignoring schedule-only words like «Однократно». */
    fun customAlarmLabelOf(node: DistilledNode): String? {
        for (raw in labels(node) + listOfNotNull(norm(node.row).takeIf { it.isNotEmpty() })) {
            if ('|' in raw) {
                val suffix = raw.substringAfter('|').trim()
                if (suffix.isNotEmpty() && suffix !in SCHEDULE_ONLY) return suffix
            }
        }
        return null
    }

    private fun extractTimeLike(text: String): String? = ToggleSetPolicy.extractTime(text)

    fun cityAliases(city: String): List<String> {
        val c = norm(city)
        val pair = WORLD_CITIES.firstOrNull { (ru, en) -> norm(ru) == c || norm(en) == c } ?: return listOf(c)
        return listOf(norm(pair.first), norm(pair.second))
    }

    /** Test cities in order of preference; the first one absent from the user's list is used. */
    val WORLD_CITIES = listOf(
        BuiltinScenarioPacks.WORLD_CITY to BuiltinScenarioPacks.WORLD_CITY_EN,
        "Сеул" to "Seoul",
        "Сингапур" to "Singapore",
        "Сидней" to "Sydney",
        "Осло" to "Oslo",
        "Ванкувер" to "Vancouver",
    )

    fun worldCityCandidates(ru: Boolean): List<String> = WORLD_CITIES.map { if (ru) it.first else it.second }

    /** Distinct list entries naming [city]. */
    fun cityMatches(nodes: List<DistilledNode>, city: String): List<DistilledNode> {
        val aliases = cityAliases(city)
        val hits = nodes.filter { n ->
            !n.editable && labels(n).any { l ->
                aliases.any { a -> l == a || l.startsWith("$a,") || l.startsWith("$a ") || l.startsWith("$a·") }
            }
        }
        val out = mutableListOf<DistilledNode>()
        for (hit in hits.sortedByDescending { it.clickable }) {
            if (out.none { overlaps(it, hit) }) out += hit
        }
        return out
    }

    fun verifyCity(nodes: List<DistilledNode>, city: String, present: Boolean): Check {
        val count = cityMatches(nodes, city).size
        return when {
            present && count == 1 -> Check(true, "city_present")
            present && count > 1 -> Check(false, "city_ambiguous")
            present -> Check(false, "city_missing")
            count == 0 -> Check(true, "city_removed")
            else -> Check(false, "city_still_present")
        }
    }

    private fun overlaps(a: DistilledNode, b: DistilledNode): Boolean {
        val at = a.top ?: return false
        val ab = a.bottom ?: return false
        val bt = b.top ?: return false
        val bb = b.bottom ?: return false
        return at < bb && bt < ab
    }

    fun addControl(nodes: List<DistilledNode>): DistilledNode? {
        val usable = nodes.filter { !ToggleSetPolicy.isToggleLike(it) && !isForbidden(it) && !isDeleteControl(it) }
        return usable.firstOrNull { ClickOcclusionPolicy.looksLikeFab(it) }
            ?: headControl(usable, ADD_WORDS, listOf("add_city", "add_clock", "city_add", "add"))
            ?: findContains(usable, listOf("добавить город", "add city", "add clock", "добавить часы", "добавить"))
            ?: roundButton(usable)
    }

    fun editModeControl(nodes: List<DistilledNode>): DistilledNode? =
        headControl(nodes, EDIT_WORDS, listOf("edit", "action_edit"))

    fun selectionBoxes(nodes: List<DistilledNode>): List<DistilledNode> =
        nodes.filter { n ->
            n.checked != null && !ClickOcclusionPolicy.isNavigationTab(n) &&
                !norm(n.cls).contains("switch") && !norm(n.cls).contains("slidingbutton")
        }

    fun boxInRow(nodes: List<DistilledNode>, target: DistilledNode): DistilledNode? =
        selectionBoxes(nodes).filter { it.id == target.id || sameRow(it, target) }
            .minByOrNull { abs((it.top ?: 0) - (target.top ?: 0)) }

    /** Number of checked selection boxes in a multi-select list. */
    fun selectedCount(nodes: List<DistilledNode>): Int =
        nodes.count { n ->
            (n.checked == true || n.selected == true) && !ClickOcclusionPolicy.isNavigationTab(n) &&
                !norm(n.cls).contains("switch") && !norm(n.cls).contains("slidingbutton")
        }

    fun selectionHeaderCount(nodes: List<DistilledNode>): Int? =
        nodes.firstNotNullOfOrNull { n ->
            labels(n).firstNotNullOfOrNull { l ->
                SELECTION.find(l)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.toIntOrNull()
            }
        }

    fun sameRow(a: DistilledNode, b: DistilledNode): Boolean {
        val at = a.top ?: return false
        val ab = a.bottom ?: return false
        val bt = b.top ?: return false
        val bb = b.bottom ?: return false
        val slack = maxOf(ab - at, bb - bt)
        return abs((at + ab) / 2 - (bt + bb) / 2) <= slack
    }

    // ---- Other apps ----

    fun searchControl(nodes: List<DistilledNode>): DistilledNode? {
        val hits = nodes.filter { n ->
            !isForbidden(n) && (
                labels(n).any { l -> SEARCH_WORDS.any { l == it || l.startsWith("$it ") } } ||
                    (viewId(n).contains("search") && (n.clickable || n.editable))
                )
        }
        return hits.firstOrNull { it.editable } ?: hits.firstOrNull { it.clickable } ?: hits.firstOrNull()
    }

    fun searchField(nodes: List<DistilledNode>): DistilledNode? {
        val fields = nodes.filter { it.editable && !isComposeField(it) }
        return fields.firstOrNull { n ->
            val key = hay(n) + " " + viewId(n)
            key.contains("search") || key.contains("поиск") || key.contains("найти") || key.contains("query")
        } ?: fields.singleOrNull()?.takeIf { f ->
            val top = f.top ?: return@takeIf false
            val bottom = nodes.maxOfOrNull { it.bottom ?: 0 } ?: 0
            bottom > 0 && top < bottom / 3
        }
    }

    fun isComposeField(node: DistilledNode): Boolean {
        val key = hay(node) + " " + viewId(node)
        return COMPOSE_FIELD_WORDS.any { key.contains(it) }
    }

    fun composeControl(nodes: List<DistilledNode>): DistilledNode? {
        val hits = nodes.filter { n ->
            !n.editable && !isForbidden(n) && (
                labels(n).any { l -> COMPOSE_WORDS.any { l == it || l.startsWith("$it ") } } ||
                    COMPOSE_IDS.any { viewId(n).contains(it) }
                )
        }
        return hits.firstOrNull { it.clickable } ?: hits.firstOrNull()
    }

    fun verifyCompose(nodes: List<DistilledNode>): Check {
        val ok = nodes.any { n ->
            (n.editable && isComposeField(n)) ||
                labels(n).any { l -> COMPOSE_SCREEN_WORDS.any { l == it || l.startsWith("$it ") } }
        }
        return Check(ok, if (ok) "compose_visible" else "compose_missing")
    }

    /** Google page check through the omnibox, tab / window title, heading or page content. */
    fun verifyPageTitle(nodes: List<DistilledNode>): Check {
        for (n in nodes) {
            val id = viewId(n)
            val cls = norm(n.cls)
            val chrome = OMNIBOX_IDS.any { id.contains(it) }
            val titled = chrome || id.contains("title") || id == "heading" || cls.contains("webview") ||
                n.editable
            for (l in labels(n)) {
                if (GOOGLE_DOMAIN.containsMatchIn(l)) {
                    return Check(true, if (chrome || n.editable) "omnibox_domain" else "domain_found")
                }
                val head = tabHead(l)
                if (head == "google" || head.startsWith("google -") || head.startsWith("google —") ||
                    head.startsWith("google –") || head.endsWith("- google") || head.endsWith("— google")
                ) {
                    return Check(true, if (titled) "title_found" else "page_content_found")
                }
                if (titled && containsWord(l, "google")) return Check(true, "title_found")
            }
        }
        return Check(false, "title_missing")
    }

    fun todayControl(nodes: List<DistilledNode>): DistilledNode? =
        nodes.firstOrNull { n ->
            (n.clickable || viewId(n).contains("today")) && (
                labels(n).any { l -> l == "сегодня" || l == "today" || l.contains("перейти к сегодня") ||
                    l.contains("jump to today") || l.contains("go to today") } ||
                    viewId(n).contains("today")
                )
        }

    fun verifyCalendar(nodes: List<DistilledNode>): Check {
        val ok = todayControl(nodes) != null || nodes.any { n ->
            labels(n).any { l -> CALENDAR_WORDS.any { l.contains(it) } }
        }
        return Check(ok, if (ok) "calendar_visible" else "calendar_missing")
    }

    fun isPlayLabel(label: String): Boolean {
        val h = tabHead(label)
        if (h in PLAY_WORDS) return true
        return PLAY_PREFIXES.any { h.startsWith("$it ") } || h.endsWith(", play video") ||
            label.endsWith("воспроизвести видео") || label.endsWith("play video")
    }

    fun playControl(nodes: List<DistilledNode>): DistilledNode? {
        val hits = nodes.filter { n ->
            !isForbidden(n) && !n.editable && mediaPauseControl(listOf(n)) == null &&
                (labels(n).any(::isPlayLabel) || isPlayId(viewId(n)))
        }
        return hits.firstOrNull { it.clickable } ?: hits.firstOrNull()
    }

    private fun isPlayId(id: String): Boolean {
        if (id.isEmpty() || id.contains("playlist") || id.contains("display") || id.contains("player_")) return false
        return id == "play" || id == "btn_play" || id == "play_btn" || id.endsWith("play_button") ||
            id.endsWith("_play") || id.contains("play_pause") || id.contains("playpause") ||
            id.contains("shuffle") || id == "play_all"
    }

    fun mediaPauseControl(nodes: List<DistilledNode>): DistilledNode? =
        nodes.firstOrNull { n ->
            val ls = labels(n)
            if (ls.any { l -> tabHead(l) in MEDIA_PAUSE_WORDS || l.startsWith("пауза ") || l.startsWith("pause ") }) {
                return@firstOrNull true
            }
            if (ls.any(::isPlayLabel)) return@firstOrNull false
            viewId(n).let { it == "pause" || it.endsWith("pause_button") || it == "btn_pause" }
        }

    fun nextControl(nodes: List<DistilledNode>): DistilledNode? =
        headControl(nodes, NEXT_WORDS, listOf("next_button", "btn_next", "skip_next", "media_next", "next"))

    fun verifyTemperature(nodes: List<DistilledNode>): Check {
        val ok = nodes.any { n -> labels(n).any { TEMPERATURE.containsMatchIn(it) } }
        return Check(ok, if (ok) "temperature_found" else "temperature_missing")
    }

    fun verifyContent(nodes: List<DistilledNode>): Check {
        val ok = nodes.count { label(it).isNotEmpty() } >= 3
        return Check(ok, if (ok) "content_visible" else "content_missing")
    }

    private val NUMBER = Regex("""\d{1,2}""")
    private val TEMPERATURE = Regex("""[-−+]?\d{1,2}\s*(°|℃|℉|градус|degree)""")
    private val SELECTION = Regex("""(?:выбрано|выбран[аоы]?|selected)\s*:?\s*(\d+)|(\d+)\s*(?:выбран|selected)""")

    private val EDITOR_TITLES = setOf(
        "новый будильник", "new alarm", "редактировать будильник", "edit alarm",
        "изменить будильник", "добавить будильник", "add alarm",
    )
    private val SAVE_WORDS = setOf("сохранить", "save", "готово", "done", "ок", "ok", "✓", "✔", "подтвердить", "confirm")
    private val SAVE_IDS = listOf("save", "done", "confirm", "button1", "action_ok")
    private val CANCEL_WORDS = setOf("отмена", "cancel", "закрыть", "close", "назад", "back")
    private val DELETE_WORDS = listOf("удалить", "delete", "remove")
    private val DELETE_IDS = listOf("delete", "remove", "trash")
    private val START_WORDS = setOf("старт", "start", "запуск", "запустить", "начать", "продолжить", "resume", "play")
    private val START_PREFIXES = listOf("старт", "start", "запустить", "начать", "запуск")
    private val EDIT_WORDS = setOf("изменить", "редактировать", "правка", "edit", "управление")
    private val TIMER_PRESET = Regex("""\d{1,2}\s*(мин|минут[аы]?|min|mins|minutes?)\.?""")
    private val GOOGLE_DOMAIN = Regex("""(^|[^a-z0-9-])(www\.)?google\.(com|ru)(?![a-z0-9-])""")
    private val OMNIBOX_IDS = listOf("url", "omnibox", "address", "location_bar", "bro_omnibox", "search_box")
    // Stop/остановить are cancel on HyperOS paused timers — not pause.
    private val PAUSE_WORDS = setOf("пауза", "pause", "приостановить")
    private val RESET_WORDS = setOf(
        "сброс", "сбросить", "reset", "отмена", "отменить", "cancel", "обнулить",
    )
    private val CANCEL_CLOCK_WORDS = setOf(
        "сброс", "сбросить", "reset", "отмена", "отменить", "cancel", "обнулить",
        "стоп", "stop", "остановить", "удалить", "delete", "закрыть", "close",
    )
    private val READOUT_ZERO = Regex("""^0+:?0{1,2}([.:]0+)?$|^0$""")
    private val READOUT_ANY = Regex("""\d{1,2}[:.,]\d{2}|\d+\s*(сек|sec|мин|min)""")
    private val SCHEDULE_ONLY = setOf(
        "однократно", "once", "без повтора", "не повторять", "every day", "ежедневно",
        "пн", "вт", "ср", "чт", "пт", "сб", "вс", "mon", "tue", "wed", "thu", "fri", "sat", "sun",
    )
    private val ADD_WORDS = setOf("+", "добавить", "add")
    private val SEARCH_WORDS = listOf("поиск", "найти", "search", "искать")
    private val COMPOSE_WORDS = listOf(
        "новое сообщение", "новый чат", "написать", "написать сообщение", "написать письмо",
        "новое письмо", "создать письмо", "начать чат", "new message", "new chat", "compose",
        "compose email", "start chat", "new conversation", "write",
    )
    private val COMPOSE_IDS = listOf("compose", "new_message", "new_chat", "start_chat", "new_conversation")
    private val COMPOSE_FIELD_WORDS = listOf(
        "сообщение", "message", "кому", "recipient", "тема", "subject", "compose", "to_field",
    )
    private val COMPOSE_SCREEN_WORDS = listOf(
        "новое сообщение", "новый чат", "кому", "new message", "new chat", "compose", "to",
        "новая группа", "new group",
    )
    private val CALENDAR_WORDS = listOf(
        "сегодня", "today", "календарь", "calendar", "месяц", "month", "неделя", "week",
        "январ", "феврал", "март", "апрел", "мая", "июн", "июл", "август", "сентябр", "октябр",
        "ноябр", "декабр", "january", "february", "march", "april", "june", "july", "august",
        "september", "october", "november", "december",
    )
    private val PLAY_WORDS = setOf(
        "воспроизвести", "воспроизведение", "играть", "play", "слушать", "смотреть",
        "shuffle", "перемешать", "перемешивание", "play all", "слушать все",
    )
    private val MEDIA_PAUSE_WORDS = setOf("пауза", "pause", "приостановить")
    private val PLAY_PREFIXES = listOf(
        "воспроизвести", "слушать", "смотреть", "play", "перемешать", "shuffle", "играть",
    )
    private val NEXT_WORDS = setOf(
        "следующий", "следующая", "следующее", "далее", "next", "next track", "следующий трек",
        "следующая песня", "следующее видео", "next video",
    )
    private val FORBIDDEN_WORDS = listOf(
        "отправить", "send", "позвонить", "вызов", "звонок", "call", "видеозвонок", "аудиозвонок",
        "купить", "buy", "purchase", "оплатить", "pay", "подписаться", "subscribe",
        "опубликовать", "publish", "post", "поделиться", "share", "переслать", "forward",
        "записаться", "заказать", "order", "checkout", "войти", "sign in", "log in",
        "голосовое сообщение", "voice message", "запись", "record",
    )
    private val FORBIDDEN_IDS = listOf(
        "send", "call_button", "dial_button", "purchase", "buy", "checkout", "payment",
        "subscribe", "publish", "share", "record",
    )
}
