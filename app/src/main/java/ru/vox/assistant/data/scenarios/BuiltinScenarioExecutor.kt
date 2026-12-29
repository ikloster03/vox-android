package ru.vox.assistant.data.scenarios

import kotlin.math.abs
import ru.vox.assistant.data.defaultapps.VoxBuiltInApps
import ru.vox.assistant.data.mediacleanup.MediaCleanupDevice
import ru.vox.assistant.data.mediacleanup.MediaNotificationControlsRunner
import ru.vox.assistant.data.scenarios.ScenarioScreenVerifiers as V
import ru.vox.assistant.data.scenarios.ScenarioScreenVerifiers.Check
import ru.vox.assistant.data.scenarios.ScenarioScreenVerifiers.ClockTab
import ru.vox.assistant.data.scenarios.ScenarioScreenVerifiers.RunState
import ru.vox.core.data.notes.NotePatch
import ru.vox.core.data.notes.VoxNotesStore
import ru.vox.core.data.tasks.TaskPatch
import ru.vox.core.data.tasks.VoxTasksStore
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.ClickOcclusionPolicy
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode
import ru.vox.feature.a11y.ToggleFlapGuard
import ru.vox.feature.a11y.ToggleSetPolicy

/** Records successful builtin UI steps for ActionMemory. */
interface ScenarioRecipeSink {
    fun begin(query: String, packageName: String, appLabel: String)
    fun click(node: DistilledNode)
    fun finish(success: Boolean)
}

/**
 * Deterministic executor for builtin scenarios. Every press goes through
 * [Run.press], which refuses send/call/purchase/post and gates deletes.
 */
class BuiltinScenarioExecutor(
    private val device: ScenarioDevice,
    private val tasks: VoxTasksStore? = null,
    private val notes: VoxNotesStore? = null,
    private val recipes: ScenarioRecipeSink? = null,
    private val media: MediaCleanupDevice? = null,
) {
    private class Halt(val status: ScenarioRunStatus, val code: String) : RuntimeException(code)

    suspend fun execute(
        item: ScenarioQueueBuilder.QueueItem,
        ctx: ScenarioBatchSession.RunContext,
    ): ScenarioResult {
        val def = item.scenario.definition
        val run = Run(item, ctx)
        val recipeQuery = if (ctx.localeIsRu) def.recipeQueryRu else def.recipeQueryEn
        val recording = recipes != null && recipeQuery != null && !ctx.isCleanup
        if (recording) recipes!!.begin(recipeQuery!!, item.packageName, item.appLabel)
        run.recording = recording
        var status = ScenarioRunStatus.PASSED
        var error: String? = null
        try {
            run.dispatch()
        } catch (halt: Halt) {
            status = halt.status
            error = halt.code
            run.closeStep(halt.status, halt.code)
        } finally {
            if (recording) {
                recipes!!.finish(status == ScenarioRunStatus.PASSED && error == null && run.completed && run.recording)
            }
        }
        if (status == ScenarioRunStatus.PASSED && !run.completed) {
            status = ScenarioRunStatus.FAILED
            error = "not_verified"
        }
        val done = run.steps.map { it.stepId }.toSet()
        val remaining = def.steps.filter { it.id !in done }
            .map { ScenarioStepResult(it.id, ScenarioRunStatus.SKIPPED) }
        return ScenarioResult(
            scenarioId = def.id,
            categoryId = item.categoryId,
            packageName = item.packageName,
            appLabel = item.appLabel,
            status = status,
            steps = run.steps + remaining,
            verifierDetail = run.verifier,
            error = error,
        )
    }

    private inner class Run(
        val item: ScenarioQueueBuilder.QueueItem,
        val ctx: ScenarioBatchSession.RunContext,
    ) {
        val def = item.scenario.definition
        val pkg = item.packageName
        val steps = mutableListOf<ScenarioStepResult>()
        var current: String? = null
        var verifier: String? = null
        var completed = false
        var recording = false
        private val flap = ToggleFlapGuard()
        private val ticking = def.artifact in setOf(
            ScenarioArtifactKind.TIMER,
            ScenarioArtifactKind.STOPWATCH,
            ScenarioArtifactKind.MEDIA,
            ScenarioArtifactKind.WORLD_CITY,
        )

        fun step(id: String) {
            closeStep(ScenarioRunStatus.PASSED, null)
            checkStop()
            current = id
        }

        fun closeStep(status: ScenarioRunStatus, detail: String?) {
            val id = current ?: return
            steps += ScenarioStepResult(id, status, detail)
            current = null
        }

        fun checkStop() {
            if (ctx.isStopRequested()) throw Halt(ScenarioRunStatus.SKIPPED, "stopped")
        }

        fun fail(code: String): Nothing = throw Halt(ScenarioRunStatus.FAILED, code)
        fun skip(code: String): Nothing = throw Halt(ScenarioRunStatus.SKIPPED, code)
        fun unsupported(code: String): Nothing = throw Halt(ScenarioRunStatus.UNSUPPORTED, code)

        fun verify(check: Check) {
            verifier = check.detail
            if (!check.passed) fail(check.detail)
            closeStep(ScenarioRunStatus.PASSED, check.detail)
            completed = true
        }

        suspend fun nodes(): List<DistilledNode> {
            checkStop()
            val screen = device.read()
            if (!screen.packageName.equals(pkg, ignoreCase = true)) fail("target_not_foreground")
            return screen.nodes
        }

        suspend fun settle(ms: Long = 700L) {
            device.settle(ms, ticking)
            checkStop()
        }

        suspend fun press(node: DistilledNode, allowDelete: Boolean = false, selfOnly: Boolean = false) {
            checkStop()
            if (V.isForbidden(node)) fail("forbidden_control")
            if (V.isDeleteControl(node) && !allowDelete) fail("delete_not_allowed")
            if (!device.click(node, pkg, selfOnly)) fail("click_failed")
            if (recording) recipes?.click(node)
            settle()
        }

        suspend fun type(node: DistilledNode, text: String) {
            checkStop()
            if (!device.setText(node, pkg, text)) fail("set_text_failed")
            settle(500L)
        }

        suspend fun back() {
            checkStop()
            if (!device.back()) fail("back_failed")
            settle()
        }

        suspend fun scroll(down: Boolean): Boolean {
            checkStop()
            val ok = device.scroll(pkg, down)
            settle(500L)
            return ok
        }

        suspend fun openApp() {
            checkStop()
            val screen = device.read()
            if (screen.packageName.equals(pkg, ignoreCase = true) && screen.nodes.isNotEmpty()) return
            if (!device.launch(pkg)) fail("launch_failed")
            awaitForeground()
        }

        suspend fun awaitForeground() {
            repeat(FOREGROUND_POLLS) {
                settle(400L)
                val screen = device.read()
                if (screen.packageName.equals(pkg, ignoreCase = true) && screen.nodes.isNotEmpty()) {
                    settle(500L)
                    return
                }
            }
            fail("target_not_foreground")
        }

        suspend fun waitFor(attempts: Int = 6, probe: (List<DistilledNode>) -> Boolean): List<DistilledNode> {
            var last = nodes()
            repeat(attempts) {
                if (probe(last)) return last
                settle(500L)
                last = nodes()
            }
            return last
        }

        fun artifact(kind: ScenarioArtifactKind): ScenarioArtifact =
            ctx.artifacts.get(pkg, kind) ?: skip("artifact_not_created")

        fun verifiedArtifact(kind: ScenarioArtifactKind): ScenarioArtifact {
            val a = artifact(kind)
            if (!a.verified) skip("artifact_not_verified")
            return a
        }

        fun track(kind: ScenarioArtifactKind, label: String, time: String? = null, id: Long? = null): ScenarioArtifact {
            val a = ScenarioArtifact(kind, pkg, label, device.nowMs(), timeHhMm = time, localId = id)
            ctx.artifacts.put(a)
            return a
        }

        fun markVerified(a: ScenarioArtifact) = ctx.artifacts.put(a.copy(verified = true))

        fun requireDeletable(a: ScenarioArtifact, matches: Int) {
            when (ScenarioDeleteSafety.canDeleteArtifact(a, pkg, matches)) {
                ScenarioDeleteSafety.DeleteDecision.ALLOW -> Unit
                ScenarioDeleteSafety.DeleteDecision.SKIP_UNIDENTIFIED -> skip("artifact_unidentified")
                ScenarioDeleteSafety.DeleteDecision.REFUSE -> skip("artifact_refused")
            }
        }

        suspend fun dispatch() {
            val id = def.id
            when {
                id == "clocks.alarm.create" -> alarmCreate()
                id == "clocks.alarm.edit" -> alarmEdit()
                id == "clocks.alarm.disable" -> alarmToggle(false)
                id == "clocks.alarm.enable" -> alarmToggle(true)
                id == "clocks.alarm.delete" -> alarmDelete()
                id == "clocks.timer.start" -> clockStart(ScenarioArtifactKind.TIMER, ClockTab.TIMER)
                id == "clocks.timer.stop" -> clockStop(ScenarioArtifactKind.TIMER, ClockTab.TIMER)
                id == "clocks.stopwatch.start" -> clockStart(ScenarioArtifactKind.STOPWATCH, ClockTab.STOPWATCH)
                id == "clocks.stopwatch.stop" -> clockStop(ScenarioArtifactKind.STOPWATCH, ClockTab.STOPWATCH)
                id == "clocks.worldclock.add_city" -> worldAdd()
                id == "clocks.worldclock.remove_city" -> worldRemove()
                id.endsWith(".open_compose_nosend") -> composeNoSend()
                id == "calls.open_search_nocall" -> searchOnly(SEARCH_QUERY)
                id == "maps.search_place" -> searchOnly(if (ctx.localeIsRu) "Москва" else "London")
                id == "browser.open_and_read_title" -> browser()
                id == "calendar.open_today" -> calendar()
                id.startsWith("tasks.") -> localItem(ScenarioArtifactKind.TASK)
                id.startsWith("notes.") -> localItem(ScenarioArtifactKind.NOTE)
                id.endsWith(".play_pause_next") -> media()
                id.endsWith(".notification_controls") -> mediaNotificationControls()
                id.endsWith(".pause") && def.artifact == ScenarioArtifactKind.MEDIA -> mediaCleanup()
                id == "weather.read_temperature" -> readOnly(V::verifyTemperature)
                id == "health.open_read" || id == "blood_glucose.open_read" -> readOnly(V::verifyContent)
                else -> unsupported("no_routine")
            }
        }

        // ---- Clock navigation ----

        suspend fun openClockTab(tab: ClockTab) {
            openApp()
            var screen = nodes()
            var backs = 0
            while (V.clockTab(screen, tab) == null && backs < 2 &&
                ClockTab.entries.none { V.clockTab(screen, it) != null }
            ) {
                leaveSubScreen(screen)
                backs++
                openApp()
                screen = nodes()
            }
            val target = V.clockTab(screen, tab) ?: unsupported("no_${tab.name.lowercase()}_tab")
            if (V.isTabSelected(target)) {
                // Recipes keep the tab press so replay works from any tab.
                if (recording) recipes?.click(target)
                return
            }
            // Never scroll horizontal ViewPager to change tabs — tap the tab only.
            press(target)
            // If click failed to select, try once more after re-read (OEM lag).
            val after = nodes()
            val selected = V.clockTab(after, tab)
            if (selected != null && !V.isTabSelected(selected) && selected.id != target.id) {
                press(selected)
            }
        }

        suspend fun leaveSubScreen(screen: List<DistilledNode>) {
            val cancel = V.cancelControl(screen)
            if (cancel != null && cancel.clickable) press(cancel) else back()
        }

        suspend fun openAlarmList() {
            openApp()
            val first = nodes()
            val tabless = ClockTab.entries.none { V.clockTab(first, it) != null }
            if (tabless && V.alarmTimes(first).isNotEmpty() && !V.looksLikeAlarmEditor(first)) return
            openClockTab(ClockTab.ALARM)
            val screen = nodes()
            if (V.looksLikeAlarmEditor(screen)) {
                leaveSubScreen(screen)
                openClockTab(ClockTab.ALARM)
            }
        }

        /** Walks the list from the top; stops early when [visit] returns true. */
        suspend fun scanList(visit: (List<DistilledNode>) -> Boolean): Boolean {
            scrollToTop()
            var screen = nodes()
            repeat(MAX_SCROLLS) {
                if (visit(screen)) return true
                val before = fingerprint(screen)
                if (!scroll(true)) return false
                screen = nodes()
                if (fingerprint(screen) == before) return false
            }
            if (visit(screen)) return true
            // An unscanned remainder could hide a matching user item.
            skip("list_too_long")
        }

        suspend fun scrollToTop() {
            var before = fingerprint(nodes())
            repeat(MAX_SCROLLS) {
                if (!scroll(false)) return
                val after = fingerprint(nodes())
                if (after == before) return
                before = after
            }
        }

        fun fingerprint(screen: List<DistilledNode>): String =
            screen.joinToString("|") { "${it.text}@${it.top}" }

        suspend fun findAlarm(a: ScenarioArtifact): Pair<List<DistilledNode>, List<DistilledNode>> {
            val times = listOfNotNull(a.timeHhMm, a.alternateTimeHhMm).distinct()
            var found: Pair<List<DistilledNode>, List<DistilledNode>> = emptyList<DistilledNode>() to emptyList()
            scanList { screen ->
                val hits = times.flatMap { V.alarmMatches(screen, it, a.label) }.distinctBy { it.id }
                if (hits.isNotEmpty()) found = screen to hits
                hits.isNotEmpty()
            }
            return found
        }

        suspend fun uniqueAlarm(a: ScenarioArtifact): Pair<List<DistilledNode>, DistilledNode> {
            openAlarmList()
            val (screen, hits) = findAlarm(a)
            if (hits.isEmpty()) skip("artifact_unidentified")
            if (hits.size > 1) skip("artifact_unidentified")
            return screen to hits.single()
        }

        // ---- Alarm ----

        suspend fun alarmCreate() {
            val label = BuiltinScenarioPacks.VOX_TEST_LABEL
            step("open")
            openAlarmList()
            step("precheck")
            val taken = mutableSetOf<String>()
            val exists = scanList { screen ->
                taken += V.alarmTimes(screen)
                V.hasLabel(screen, label)
            }
            if (exists) skip("artifact_already_exists")
            val minutes = V.freeAlarmTime(
                device.localMinutes() + BuiltinScenarioPacks.ALARM_OFFSET_MINUTES,
                taken,
            ) ?: skip("no_free_time")
            val time = V.formatTime(minutes)

            step("create")
            val a = track(ScenarioArtifactKind.ALARM, label, time)
            val m = ((minutes % 1440) + 1440) % 1440
            var viaIntent = device.setAlarm(pkg, m / 60, m % 60, label)
            if (viaIntent) {
                settle(1_200L)
                awaitForeground()
            } else {
                // Xiaomi: FAB «+» then set time / save (no Vox-owned alarm store).
                openAlarmList()
                val fab = V.addControl(nodes()) ?: run {
                    ctx.artifacts.remove(pkg, ScenarioArtifactKind.ALARM)
                    unsupported("set_alarm_unsupported")
                }
                press(fab)
            }
            var after = nodes()
            if (!V.looksLikeAlarmEditor(after) && !viaIntent) {
                settle(700L)
                after = nodes()
            }
            if (V.looksLikeAlarmEditor(after)) {
                if (!V.hasLabel(after, label)) {
                    val field = after.firstOrNull { it.editable && !isPickerInput(it) }
                        ?: run {
                            leaveSubScreen(after)
                            fail("alarm_label_missing")
                        }
                    type(field, label)
                }
                // Nudge minute picker toward the free time when opened via FAB.
                if (!viaIntent) {
                    val current = V.minutePicker(nodes())?.let { V.pickerValue(it, nodes()) }
                    if (current != null) {
                        adjustMinutes(current, m % 60)
                    }
                }
                val save = V.saveControl(nodes()) ?: fail("alarm_save_missing")
                press(save)
            } else if (!viaIntent) {
                ctx.artifacts.remove(pkg, ScenarioArtifactKind.ALARM)
                fail("alarm_editor_missing")
            }

            step("verify")
            openAlarmList()
            val (screen, hits) = findAlarm(a)
            if (hits.isEmpty()) {
                verifier = "alarm_not_found"
                fail("alarm_not_found")
            }
            val check = V.verifyAlarm(screen, time, label, desired = true)
            if (hits.size == 1) markVerified(a)
            verify(check)
        }

        fun isPickerInput(node: DistilledNode): Boolean =
            V.viewId(node).contains("numberpicker") || V.viewId(node).contains("input_hour") ||
                V.viewId(node).contains("input_minute")

        suspend fun openAlarmEditor(a: ScenarioArtifact, screen: List<DistilledNode>, sw: DistilledNode) {
            val time = ToggleSetPolicy.timeOf(sw) ?: a.timeHhMm ?: skip("artifact_unidentified")
            val body = V.alarmRowBody(screen, sw, time, a.label) ?: fail("alarm_row_missing")
            press(body)
            val editor = waitFor(4) { V.looksLikeAlarmEditor(it) || V.deleteControl(it) != null }
            if (!V.hasLabel(editor, a.label)) {
                if (V.looksLikeAlarmEditor(editor)) leaveSubScreen(editor)
                skip("artifact_unidentified")
            }
        }

        suspend fun alarmEdit() {
            val a = verifiedArtifact(ScenarioArtifactKind.ALARM)
            step("find")
            val (screen, sw) = uniqueAlarm(a)
            val oldTime = a.timeHhMm ?: skip("artifact_unidentified")
            val old = V.parseTime(oldTime) ?: skip("artifact_unidentified")
            val shift = BuiltinScenarioPacks.ALARM_EDIT_SHIFT_MINUTES
            // Stay inside the hour so only the minute wheel has to move.
            val delta = if (old % 60 + shift < 60) shift else -shift
            val newTime = V.formatTime(old + delta)
            if (newTime in V.alarmTimes(screen)) skip("no_free_time")

            step("edit")
            openAlarmEditor(a, screen, sw)
            val editor = nodes()
            if (!V.looksLikeAlarmEditor(editor)) {
                // Inline expansion: open the time picker.
                val timeNode = editor.firstOrNull { ToggleSetPolicy.extractTime(it.text) == oldTime && it.clickable }
                    ?: fail("alarm_editor_missing")
                press(timeNode)
            }
            adjustMinutes(old % 60, (old + delta) % 60)
            val save = V.saveControl(nodes()) ?: fail("alarm_save_missing")
            ctx.artifacts.put(a.copy(timeHhMm = newTime, alternateTimeHhMm = oldTime))
            press(save)

            step("verify")
            openAlarmList()
            val updated = a.copy(timeHhMm = newTime, alternateTimeHhMm = null)
            val (list, hits) = findAlarm(updated)
            if (hits.size != 1) {
                verifier = "alarm_edit_not_applied"
                fail("alarm_edit_not_applied")
            }
            if (V.alarmMatches(list, oldTime, a.label).isNotEmpty()) fail("alarm_old_time_present")
            ctx.artifacts.put(updated)
            val desired = ToggleSetPolicy.resolveChecked(sw) ?: true
            verify(V.verifyAlarm(list, newTime, a.label, desired))
        }

        suspend fun adjustMinutes(from: Int, to: Int) {
            val screen = nodes()
            val input = screen.firstOrNull { it.editable && V.viewId(it).contains("minute") }
            if (input != null) {
                type(input, to.toString())
                return
            }
            var picker = V.minutePicker(screen) ?: unsupported("no_minute_picker")
            val start = V.pickerValue(picker, screen)
            if (start != null && start != from) fail("minute_picker_mismatch")
            val forward = to > from
            repeat(kotlin.math.abs(to - from)) {
                checkStop()
                if (!device.stepPicker(picker, pkg, forward)) fail("minute_picker_failed")
                settle(250L)
                picker = V.minutePicker(nodes()) ?: fail("minute_picker_lost")
            }
            val end = V.pickerValue(picker, nodes())
            if (end != null && end != to) {
                leaveSubScreen(nodes())
                fail("minute_picker_mismatch")
            }
        }

        suspend fun alarmToggle(desired: Boolean) {
            val a = verifiedArtifact(ScenarioArtifactKind.ALARM)
            val time = a.timeHhMm ?: skip("artifact_unidentified")
            step("find")
            var (screen, sw) = uniqueAlarm(a)
            if (ClickOcclusionPolicy.shouldRefuse(sw, screen, device.occludingWindows()) != null) {
                scroll(true)
                screen = nodes()
                sw = V.alarmMatches(screen, time, a.label).singleOrNull() ?: skip("artifact_unidentified")
                if (ClickOcclusionPolicy.shouldRefuse(sw, screen, device.occludingWindows()) != null) {
                    fail("switch_occluded")
                }
            }
            step("toggle")
            val result = ToggleSetPolicy.execute(
                target = sw,
                desired = desired,
                guard = flap,
                read = { nodes() },
                click = { node ->
                    checkStop()
                    device.click(node, pkg, selfOnly = true)
                },
                settle = { settle() },
                localeRu = ctx.localeIsRu,
                log = { VoxDebugLog.i(TAG, it) },
            )
            if (!result.verified) {
                verifier = "toggle_failed"
                fail("toggle_failed")
            }
            step("verify")
            verify(V.verifyAlarm(nodes(), time, a.label, desired))
        }

        suspend fun alarmDelete() {
            val a = artifact(ScenarioArtifactKind.ALARM)
            step("find")
            openAlarmList()
            val (screen, hits) = findAlarm(a)
            if (hits.isEmpty() && !a.verified && !scanList { V.hasLabel(it, a.label) }) {
                // Creation never produced an alarm.
                if (ctx.isCleanup) {
                    verify(Check(true, "nothing_to_clean"))
                    return
                }
            }
            requireDeletable(a, hits.size)
            val sw = hits.single()

            step("delete")
            val time = ToggleSetPolicy.timeOf(sw) ?: a.timeHhMm ?: skip("artifact_unidentified")
            val body = V.alarmRowBody(screen, sw, time, a.label) ?: skip("artifact_unidentified")
            press(body)
            val opened = waitFor(4) { V.deleteControl(it) != null || V.looksLikeAlarmEditor(it) }
            val delete = V.deleteControl(opened)
            if (delete != null) {
                if (!V.hasLabel(opened, a.label)) {
                    leaveSubScreen(opened)
                    skip("artifact_unidentified")
                }
                if (!V.looksLikeAlarmEditor(opened) && V.alarmTimes(opened).size > 1 &&
                    !inlineDeleteBelongs(opened, delete, a.label)
                ) {
                    skip("artifact_unidentified")
                }
                press(delete, allowDelete = true)
                confirmDeleteIfAsked()
            } else {
                if (V.looksLikeAlarmEditor(opened)) leaveSubScreen(opened)
                openAlarmList()
                val (again, againHits) = findAlarm(a)
                requireDeletable(a, againHits.size)
                val againBody = V.alarmRowBody(again, againHits.single(), time, a.label)
                    ?: skip("artifact_unidentified")
                selectAndDelete(againBody) { n ->
                    val needle = V.norm(a.label)
                    V.hay(n).contains(needle) || V.norm(n.row).contains(needle)
                }
            }

            step("verify")
            openAlarmList()
            val stillThere = scanList { V.hasLabel(it, a.label) }
            verify(Check(!stillThere, if (stillThere) "alarm_still_present" else "alarm_deleted"))
        }

        /** Inline delete on an expanded card must sit right below the labelled row. */
        fun inlineDeleteBelongs(screen: List<DistilledNode>, delete: DistilledNode, label: String): Boolean {
            val needle = V.norm(label)
            if (V.norm(delete.row).contains(needle)) return true
            val deletes = screen.count { V.isDeleteControl(it) }
            if (deletes != 1) return false
            val anchor = screen.firstOrNull { V.hay(it).contains(needle) } ?: return false
            val top = delete.top ?: return false
            val anchorTop = anchor.top ?: return false
            if (top < anchorTop) return false
            return screen.none { n ->
                ToggleSetPolicy.isToggleLike(n) && ToggleSetPolicy.timeOf(n) != null &&
                    (n.top ?: 0) > anchorTop + 1 && (n.top ?: 0) < top &&
                    !V.norm(n.row).contains(needle)
            }
        }

        suspend fun confirmDeleteIfAsked() {
            val screen = nodes()
            val dialog = screen.any { n ->
                V.labels(n).any { l ->
                    (l.contains("удалить") || l.contains("delete") || l.contains("remove")) &&
                        (l.contains("?") || l.contains("будет") || l.contains("will be"))
                }
            }
            if (!dialog) return
            val confirm = V.confirmDeleteControl(screen) ?: fail("delete_confirm_missing")
            press(confirm, allowDelete = true)
        }

        suspend fun selectAndDelete(target: DistilledNode, isArtifact: (DistilledNode) -> Boolean) {
            checkStop()
            if (!device.longClick(target, pkg)) fail("long_click_failed")
            settle()
            val screen = nodes()
            if (!V.onlyOneSelected(screen, isArtifact)) {
                back()
                skip("artifact_unidentified")
            }
            val delete = V.deleteControl(screen) ?: run {
                back()
                fail("delete_control_missing")
            }
            press(delete, allowDelete = true)
            confirmDeleteIfAsked()
        }

        // ---- Timer / stopwatch ----

        suspend fun clockStart(kind: ScenarioArtifactKind, tab: ClockTab) {
            step("open")
            openApp()
            step("tab")
            openClockTab(tab)
            step("start")
            val screen = nodes()
            val state = V.runState(screen)
            when (state) {
                RunState.RUNNING, RunState.PAUSED -> skip("already_in_use")
                RunState.IDLE, RunState.UNKNOWN -> Unit
            }
            val start = V.startControl(screen)
            if (kind == ScenarioArtifactKind.TIMER) {
                if (state == RunState.UNKNOWN && (V.resetControl(screen) != null || V.deleteControl(screen) != null)) {
                    skip("already_in_use")
                }
                val a = track(kind, BuiltinScenarioPacks.VOX_TEST_LABEL)
                try {
                    var started = false
                    if (device.setTimer(pkg, TIMER_SECONDS, BuiltinScenarioPacks.VOX_TEST_LABEL)) {
                        settle(1_000L)
                        awaitForeground()
                        openClockTab(tab)
                        var now = nodes()
                        if (V.runState(now) != RunState.RUNNING) {
                            val go = V.startControl(now) ?: V.saveControl(now)
                            if (go != null) {
                                press(go)
                                started = true
                            }
                            now = nodes()
                            if (V.runState(now) != RunState.RUNNING) openClockTab(tab)
                        } else {
                            started = true
                        }
                    }
                    if (!started || V.runState(nodes()) != RunState.RUNNING) {
                        // Xiaomi timer: pick a duration/preset, then press start.
                        pickTimerDuration()
                        val go = V.startControl(nodes()) ?: start
                        if (go != null) {
                            press(go)
                            started = true
                        }
                    }
                    if (!started && V.runState(nodes()) != RunState.RUNNING) {
                        ctx.artifacts.remove(pkg, kind)
                        unsupported("no_timer_start")
                    }
                    finishClockStart(a)
                } catch (halt: Halt) {
                    if (halt.status != ScenarioRunStatus.PASSED) {
                        ctx.artifacts.remove(pkg, kind)
                    }
                    throw halt
                }
                return
            }
            val go = start ?: unsupported("no_stopwatch_start")
            val a = track(kind, BuiltinScenarioPacks.VOX_TEST_LABEL)
            try {
                press(go)
                finishClockStart(a)
            } catch (halt: Halt) {
                if (halt.status != ScenarioRunStatus.PASSED) {
                    ctx.artifacts.remove(pkg, kind)
                }
                throw halt
            }
        }

        /** Sets a short duration on Xiaomi-style timer pickers or taps a preset chip. */
        suspend fun pickTimerDuration() {
            val screen = nodes()
            val preset = screen.firstOrNull { n ->
                n.clickable && V.labels(n).any { l ->
                    l.contains("1 мин") || l.contains("1 min") || l.contains("5 мин") ||
                        l.contains("5 min") || l == "1:00" || l == "5:00"
                }
            }
            if (preset != null) {
                press(preset)
                return
            }
            val pickers = V.pickers(screen)
            if (pickers.isNotEmpty()) {
                // Nudge minute/second wheels toward a non-zero duration.
                val wheel = pickers.last()
                repeat(3) {
                    if (!device.stepPicker(wheel, pkg, forward = true)) return
                    settle(200L)
                }
            }
        }

        suspend fun finishClockStart(a: ScenarioArtifact) {
            step("verify")
            val screen = waitFor(4) { V.runState(it) == RunState.RUNNING }
            val check = V.verifyRunning(screen, true)
            if (check.passed) {
                markVerified(a)
                verify(check)
            } else {
                ctx.artifacts.remove(pkg, a.kind)
                fail(check.detail)
            }
        }

        suspend fun clockStop(kind: ScenarioArtifactKind, tab: ClockTab) {
            artifact(kind)
            step("stop")
            openClockTab(tab)
            V.pauseControl(nodes())?.let { press(it) }
            step("reset")
            val paused = nodes()
            val reset = V.resetControl(paused)
            if (reset != null) {
                press(reset)
            } else if (kind == ScenarioArtifactKind.TIMER && V.runState(paused) != RunState.IDLE) {
                // Some clocks remove a single timer with its own delete button.
                val labelled = V.hasLabel(paused, BuiltinScenarioPacks.VOX_TEST_LABEL)
                val delete = paused.filter { V.isDeleteControl(it) }.singleOrNull()
                if (labelled && delete != null) press(delete, allowDelete = true)
            }
            step("verify")
            verify(V.verifyRunning(nodes(), false))
        }

        // ---- World clock ----

        suspend fun worldAdd() {
            val city = if (ctx.localeIsRu) BuiltinScenarioPacks.WORLD_CITY else BuiltinScenarioPacks.WORLD_CITY_EN
            step("open")
            openApp()
            step("tab")
            openClockTab(ClockTab.WORLD)
            step("add")
            if (scanList { V.cityMatches(it, city).isNotEmpty() }) skip("artifact_already_exists")
            val add = V.addControl(nodes()) ?: unsupported("no_add_city")
            press(add)
            var picker = waitFor(4) { s -> s.any { it.editable } || V.searchControl(s) != null }
            var field = picker.firstOrNull { it.editable }
            if (field == null) {
                V.searchControl(picker)?.let { press(it) }
                picker = nodes()
                field = picker.firstOrNull { it.editable }
            }
            val search = field ?: fail("city_search_missing")
            type(search, city)
            val results = waitFor(6) { V.cityMatches(it, city).isNotEmpty() }
            val hit = V.cityMatches(results, city).firstOrNull() ?: fail("city_not_in_results")
            val a = track(ScenarioArtifactKind.WORLD_CITY, city)
            press(hit)

            step("verify")
            openClockTab(ClockTab.WORLD)
            var check = Check(false, "city_missing")
            scanList { s ->
                check = V.verifyCity(s, city, present = true)
                check.detail != "city_missing"
            }
            if (check.passed) markVerified(a)
            verify(check)
        }

        suspend fun worldRemove() {
            val a = artifact(ScenarioArtifactKind.WORLD_CITY)
            step("find")
            openClockTab(ClockTab.WORLD)
            var hits = emptyList<DistilledNode>()
            scanList { s ->
                hits = V.cityMatches(s, a.label)
                hits.isNotEmpty()
            }
            if (hits.isEmpty() && !a.verified && ctx.isCleanup) {
                verify(Check(true, "nothing_to_clean"))
                return
            }
            requireDeletable(a, hits.size)
            step("delete")
            val aliases = V.cityAliases(a.label)
            val target = hits.single()
            try {
                selectAndDelete(target) { n ->
                    val key = V.hay(n) + " " + V.norm(n.row)
                    aliases.any { key.contains(it) }
                }
            } catch (halt: Halt) {
                // Xiaomi: edit-mode trash near the city row.
                if (halt.status == ScenarioRunStatus.SKIPPED || halt.code == "long_click_failed") {
                    openClockTab(ClockTab.WORLD)
                    val again = V.cityMatches(nodes(), a.label).singleOrNull() ?: throw halt
                    press(again)
                    val delete = V.deleteControl(nodes()) ?: throw halt
                    press(delete, allowDelete = true)
                    confirmDeleteIfAsked()
                } else {
                    throw halt
                }
            }
            step("verify")
            openClockTab(ClockTab.WORLD)
            val present = scanList { V.cityMatches(it, a.label).isNotEmpty() }
            verify(Check(!present, if (present) "city_still_present" else "city_removed"))
        }

        // ---- Communication ----

        suspend fun runSearch(query: String) {
            val screen = nodes()
            val control = V.searchControl(screen) ?: unsupported("no_search")
            if (!control.editable) press(control)
            // Gmail / others: re-resolve EditText after focus change.
            val opened = waitFor(6) { V.searchField(it) != null || it.any { n -> n.editable } }
            var field = V.searchField(opened)
                ?: opened.firstOrNull { it.editable && !V.isComposeField(it) }
                ?: fail("search_field_missing")
            if (!typeWithFallback(field, query)) fail("set_text_failed")
            val typed = nodes().firstOrNull { it.editable && V.norm(it.text).contains(V.norm(query)) }
                ?: fail("search_text_missing")
            typeWithFallback(typed, "")
        }

        suspend fun typeWithFallback(node: DistilledNode, text: String): Boolean {
            checkStop()
            if (device.setText(node, pkg, text)) {
                settle(500L)
                return true
            }
            // Re-resolve after focus, then clipboard / IME paste fallback.
            val fresh = nodes().firstOrNull { it.editable && (it.id == node.id || overlapsSearch(it, node)) }
                ?: nodes().firstOrNull { it.editable }
            if (fresh != null && device.setText(fresh, pkg, text)) {
                settle(500L)
                return true
            }
            val target = fresh ?: node
            if (device.pasteText(target, pkg, text)) {
                settle(500L)
                return true
            }
            return false
        }

        fun overlapsSearch(a: DistilledNode, b: DistilledNode): Boolean {
            val at = a.top ?: return false
            val bt = b.top ?: return false
            return abs(at - bt) < 120
        }

        suspend fun composeNoSend() {
            step("open")
            openApp()
            step("search")
            runSearch(SEARCH_QUERY)
            leaveSearch()
            step("compose")
            val compose = V.composeControl(nodes()) ?: unsupported("no_compose")
            press(compose)
            val screen = waitFor(4) { V.verifyCompose(it).passed }
            val check = V.verifyCompose(screen)
            step("back")
            back()
            val after = device.read()
            if (after.packageName.equals(pkg, ignoreCase = true) && V.verifyCompose(after.nodes).passed &&
                V.composeControl(after.nodes) == null
            ) {
                back()
            }
            verify(check)
        }

        suspend fun leaveSearch() {
            repeat(2) {
                val screen = nodes()
                if (V.searchField(screen) == null) return
                val cancel = V.cancelControl(screen)
                if (cancel != null && cancel.clickable) press(cancel) else back()
                openApp()
            }
        }

        suspend fun searchOnly(query: String) {
            step("open")
            openApp()
            step("search")
            runSearch(query)
            step("back")
            back()
            verify(Check(true, "search_ok"))
        }

        // ---- Other ----

        suspend fun browser() {
            step("open_url")
            if (!device.openUrl(pkg, TEST_URL)) fail("open_url_failed")
            awaitForeground()
            settle(1_200L)
            step("verify")
            val screen = waitFor(20) { V.verifyPageTitle(it).passed }
            verify(V.verifyPageTitle(screen))
        }

        suspend fun calendar() {
            step("open")
            openApp()
            step("today")
            val today = V.todayControl(nodes())
            if (today != null) press(today) else recording = false
            step("verify")
            verify(V.verifyCalendar(nodes()))
        }

        suspend fun readOnly(probe: (List<DistilledNode>) -> Check) {
            step("open")
            openApp()
            step("verify")
            verify(probe(waitFor(8) { probe(it).passed }))
        }

        suspend fun media() {
            step("open")
            openApp()
            step("play")
            if (V.mediaPauseControl(nodes()) != null) skip("already_in_use")
            startMediaPlayback()
            val a = track(ScenarioArtifactKind.MEDIA, "media")
            val playing = waitFor(8) {
                V.mediaPauseControl(it) != null || media?.sessionsFor(pkg)?.any { s -> s.playing } == true
            }
            val sessionPlaying = media?.sessionsFor(pkg)?.any { it.playing } == true
            if (V.mediaPauseControl(playing) == null && !sessionPlaying) fail("media_not_playing")
            markVerified(a)
            step("pause")
            val pause = V.mediaPauseControl(nodes())
            if (pause != null) {
                press(pause)
            } else {
                media?.sessionsFor(pkg)?.firstOrNull { it.playing }?.let { media.pauseSession(it) }
                    ?: unsupported("no_pause_control")
            }
            val paused = waitFor(4) {
                V.mediaPauseControl(it) == null && media?.sessionsFor(pkg)?.none { s -> s.playing } != false
            }
            if (V.mediaPauseControl(paused) != null) fail("media_not_paused")
            step("next")
            val next = V.nextControl(nodes())
            if (next == null) {
                // Optional step — partial pass.
                closeStep(ScenarioRunStatus.UNSUPPORTED, "no_next_control")
                verify(Check(true, "media_ok"))
                return
            }
            press(next)
            verify(Check(true, "media_ok"))
        }

        suspend fun startMediaPlayback() {
            var play = V.playControl(nodes())
            if (play == null) {
                V.mediaLibraryTab(nodes())?.let { press(it) }
                play = V.playControl(nodes())
            }
            if (play != null) {
                press(play)
                return
            }
            val item = V.playableItem(nodes()) ?: unsupported("no_play_control")
            press(item)
            // After opening an item, try an explicit play control if still idle.
            settle(800L)
            if (V.mediaPauseControl(nodes()) == null && media?.sessionsFor(pkg)?.none { it.playing } != false) {
                V.playControl(nodes())?.let { press(it) }
            }
        }

        suspend fun mediaCleanup() {
            artifact(ScenarioArtifactKind.MEDIA)
            step("pause")
            openApp()
            V.mediaPauseControl(nodes())?.let { press(it) }
            media?.sessionsFor(pkg)?.firstOrNull { it.playing }?.let { media.pauseSession(it) }
            val screen = waitFor(4) { V.mediaPauseControl(it) == null }
            val still = V.mediaPauseControl(screen) != null ||
                (media?.sessionsFor(pkg)?.any { it.playing } == true)
            verify(Check(!still, if (still) "media_still_playing" else "media_paused"))
        }

        suspend fun mediaNotificationControls() {
            val bridge = media ?: unsupported("no_media_bridge")
            step("open")
            openApp()
            step("play")
            if (V.mediaPauseControl(nodes()) != null || bridge.sessionsFor(pkg).any { it.playing }) {
                skip("already_in_use")
            }
            startMediaPlayback()
            val a = track(ScenarioArtifactKind.MEDIA, "media")
            val playingUi = waitFor(8) {
                V.mediaPauseControl(it) != null || bridge.sessionsFor(pkg).any { s -> s.playing }
            }
            val sessionPlaying = bridge.sessionsFor(pkg).any { it.playing }
            if (V.mediaPauseControl(playingUi) == null && !sessionPlaying && !bridge.isMusicActive()) {
                fail("media_not_playing")
            }
            markVerified(a)

            // Optional lock-screen check: never lock; skip when unlocked.
            if (bridge.isDeviceLocked()) {
                VoxDebugLog.i(TAG, "lock_screen media check skipped (optional)")
            }

            val nc = MediaNotificationControlsRunner(bridge).run(pkg)
            when (nc.outcome) {
                MediaNotificationControlsRunner.Outcome.PASSED -> {
                    // Record shade control steps only when they actually passed.
                    for (id in listOf("shade", "pause", "play_notif", "pause_again", "dismiss")) {
                        steps += ScenarioStepResult(id, ScenarioRunStatus.PASSED, nc.reason)
                    }
                    current = null
                    verify(Check(true, nc.reason.ifBlank { "media_notification_ok" }))
                }
                MediaNotificationControlsRunner.Outcome.UNSUPPORTED,
                MediaNotificationControlsRunner.Outcome.SKIPPED,
                -> {
                    for (id in listOf("shade", "pause", "play_notif", "pause_again", "dismiss")) {
                        steps += ScenarioStepResult(id, ScenarioRunStatus.UNSUPPORTED, nc.reason)
                    }
                    current = null
                    unsupported(nc.reason.ifBlank { "package_notification_unmatched" })
                }
                MediaNotificationControlsRunner.Outcome.FAILED -> {
                    for (id in listOf("shade", "pause", "play_notif", "pause_again", "dismiss")) {
                        steps += ScenarioStepResult(id, ScenarioRunStatus.FAILED, nc.reason)
                    }
                    current = null
                    fail(nc.reason.ifBlank { "shade_controls_failed" })
                }
            }
        }

        // ---- Vox tasks / notes ----

        fun localItem(kind: ScenarioArtifactKind) {
            if (!VoxBuiltInApps.isVoxPackage(pkg)) unsupported("external_app")
            val store = localStore(kind) ?: unsupported("no_store")
            val label = BuiltinScenarioPacks.VOX_TEST_LABEL
            when (def.id.substringAfter('.')) {
                "create" -> {
                    step("create")
                    val (id, createdAt) = store.create(label)
                    val a = ScenarioArtifact(kind, pkg, label, createdAt, localId = id)
                    ctx.artifacts.put(a)
                    step("verify")
                    val ok = store.get(id)?.first == label
                    if (ok) markVerified(a)
                    verify(Check(ok, if (ok) "item_created" else "item_missing"))
                }
                "edit" -> {
                    val a = verifiedArtifact(kind)
                    val id = a.localId ?: skip("artifact_unidentified")
                    step("edit")
                    requireLocal(store, a)
                    val edited = "$label 2"
                    store.rename(id, edited)
                    ctx.artifacts.put(a.copy(label = edited))
                    step("verify")
                    val ok = store.get(id)?.first == edited
                    verify(Check(ok, if (ok) "item_edited" else "item_edit_failed"))
                }
                "delete" -> {
                    val a = artifact(kind)
                    val id = a.localId ?: skip("artifact_unidentified")
                    step("delete")
                    requireLocal(store, a)
                    store.delete(id)
                    step("verify")
                    val gone = store.get(id) == null
                    verify(Check(gone, if (gone) "item_deleted" else "item_still_present"))
                }
                else -> unsupported("no_routine")
            }
        }

        fun requireLocal(store: LocalItems, a: ScenarioArtifact) {
            val current = a.localId?.let(store::get)
            val matches = if (current != null && current.first == a.label && current.second == a.createdAtMs) 1 else 0
            requireDeletable(a, matches)
        }
    }

    private interface LocalItems {
        fun create(title: String): Pair<Long, Long>
        fun get(id: Long): Pair<String, Long>?
        fun rename(id: Long, title: String)
        fun delete(id: Long)
    }

    private fun localStore(kind: ScenarioArtifactKind): LocalItems? = when (kind) {
        ScenarioArtifactKind.TASK -> tasks?.let { s ->
            object : LocalItems {
                override fun create(title: String) = s.createTask(title).let { it.id to it.createdAtMs }
                override fun get(id: Long) = s.getTask(id)?.let { it.title to it.createdAtMs }
                override fun rename(id: Long, title: String) {
                    s.updateTask(id, TaskPatch(title = title))
                }
                override fun delete(id: Long) {
                    s.deleteTask(id)
                }
            }
        }
        ScenarioArtifactKind.NOTE -> notes?.let { s ->
            object : LocalItems {
                override fun create(title: String) = s.createNote(title, title).let { it.id to it.createdAtMs }
                override fun get(id: Long) = s.getNote(id)?.let { it.title to it.createdAtMs }
                override fun rename(id: Long, title: String) {
                    s.updateNote(id, NotePatch(title = title))
                }
                override fun delete(id: Long) {
                    s.deleteNote(id)
                }
            }
        }
        else -> null
    }

    companion object {
        private const val TAG = "ScenarioBuiltin"
        private const val FOREGROUND_POLLS = 15
        private const val MAX_SCROLLS = 8
        private const val TIMER_SECONDS = 300
        const val SEARCH_QUERY = "Vox"
        const val TEST_URL = "https://google.com"
    }
}
