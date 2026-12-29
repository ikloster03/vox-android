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

        /** Press for navigation and start controls; falls back to a tap on the node. */
        suspend fun pressSafe(node: DistilledNode) {
            checkStop()
            if (V.isForbidden(node)) fail("forbidden_control")
            if (V.isDeleteControl(node)) fail("delete_not_allowed")
            if (!device.click(node, pkg) && !device.tap(node, pkg)) fail("click_failed")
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
            // Never scroll the horizontal ViewPager to change tabs — tap the tab only.
            val clicked = device.click(target, pkg) || device.tap(target, pkg)
            if (clicked) {
                if (recording) recipes?.click(target)
                settle()
            }
            val after = nodes()
            if (V.clockPageShows(after, tab)) return
            val again = V.clockTab(after, tab)
            val otherSelected = ClockTab.entries.any { t ->
                t != tab && V.clockTab(after, t)?.let(V::isTabSelected) == true
            }
            if (!clicked || otherSelected) {
                if (again == null || !device.tap(again, pkg)) {
                    if (!clicked) fail("click_failed")
                    return
                }
                settle()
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
            if (isXiaomiClock && createAlarmViaFab(a, m, label)) {
                // Created through the system Clock editor.
            } else if (device.setAlarm(pkg, m / 60, m % 60, label)) {
                settle(1_200L)
                awaitForeground()
                val after = nodes()
                if (V.looksLikeAlarmEditor(after)) {
                    if (!V.hasLabel(after, label)) {
                        val field = after.firstOrNull { it.editable && !isPickerInput(it) }
                            ?: run {
                                leaveSubScreen(after)
                                fail("alarm_label_missing")
                            }
                        type(field, label)
                    }
                    val save = V.saveControl(nodes()) ?: fail("alarm_save_missing")
                    pressSafe(save)
                }
            } else if (isXiaomiClock || !createAlarmViaFab(a, m, label)) {
                ctx.artifacts.remove(pkg, ScenarioArtifactKind.ALARM)
                unsupported("set_alarm_unsupported")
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

        val isXiaomiClock: Boolean get() = pkg.equals(XIAOMI_CLOCK, ignoreCase = true)

        /**
         * FAB «+» → set time and label → save in the system Clock. Returns false,
         * with the editor cancelled, when this path cannot be completed.
         */
        suspend fun createAlarmViaFab(a: ScenarioArtifact, minutes: Int, label: String): Boolean {
            val fab = V.addControl(nodes()) ?: return false
            if (V.isForbidden(fab) || V.isDeleteControl(fab)) return false
            if (!device.click(fab, pkg) && !device.tap(fab, pkg)) return false
            settle()
            val editor = waitFor(4) { V.looksLikeAlarmEditor(it) }
            if (!V.looksLikeAlarmEditor(editor)) {
                openAlarmList()
                return false
            }
            suspend fun cancel(): Boolean {
                val now = nodes()
                if (V.looksLikeAlarmEditor(now)) leaveSubScreen(now)
                openAlarmList()
                return false
            }
            if (!setAlarmLabel(label)) return cancel()
            if (!setPicker(minutes / 60, 24, V::hourPicker, "hour")) return cancel()
            if (!setPicker(minutes % 60, 60, V::minutePicker, "minute")) return cancel()
            val save = V.saveControl(nodes()) ?: return cancel()
            VoxDebugLog.i(TAG, "alarm via fab time=${a.timeHhMm}")
            pressSafe(save)
            return true
        }

        suspend fun setAlarmLabel(label: String): Boolean {
            var screen = nodes()
            var field = screen.firstOrNull { it.editable && !isPickerInput(it) }
            if (field == null) {
                val row = V.findContains(screen, listOf("описание", "название", "метка", "подпись", "label", "name", "remark"))
                    ?: return false
                if (V.isForbidden(row) || V.isDeleteControl(row)) return false
                if (!device.click(row, pkg) && !device.tap(row, pkg)) return false
                settle()
                screen = waitFor(3) { s -> s.any { it.editable && !isPickerInput(it) } }
                field = screen.firstOrNull { it.editable && !isPickerInput(it) } ?: return false
                if (!typeWithFallback(field, label)) {
                    back()
                    return false
                }
                val dialog = nodes()
                if (V.pickers(dialog).isEmpty()) {
                    val ok = V.saveControl(dialog) ?: return false
                    pressSafe(ok)
                }
            } else if (!typeWithFallback(field, label)) {
                return false
            }
            return V.hasLabel(nodes(), label)
        }

        suspend fun setPicker(
            to: Int,
            range: Int,
            find: (List<DistilledNode>) -> DistilledNode?,
            key: String,
        ): Boolean {
            var screen = nodes()
            val input = screen.firstOrNull { it.editable && V.viewId(it).contains(key) }
            if (input != null) return typeWithFallback(input, to.toString())
            var picker = find(screen) ?: return false
            val from = V.pickerValue(picker, screen) ?: return false
            if (from == to) return true
            val up = ((to - from) % range + range) % range
            val forward = up <= range / 2
            val count = if (forward) up else range - up
            repeat(count) {
                checkStop()
                if (!device.stepPicker(picker, pkg, forward)) return false
                settle(150L)
                screen = nodes()
                picker = find(screen) ?: return false
            }
            return V.pickerValue(picker, screen) == to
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
            if (kind == ScenarioArtifactKind.TIMER && state == RunState.UNKNOWN &&
                (V.resetControl(screen) != null || V.deleteControl(screen) != null)
            ) {
                skip("already_in_use")
            }
            if (isTicking(screen)) skip("already_in_use")

            if (kind == ScenarioArtifactKind.TIMER) {
                val a = track(kind, BuiltinScenarioPacks.VOX_TEST_LABEL)
                val uiFirst = isXiaomiClock
                var started = if (uiFirst) startTimerInUi() else startTimerByIntent(tab)
                if (!started) {
                    openClockTab(tab)
                    started = if (uiFirst) startTimerByIntent(tab) else startTimerInUi()
                }
                if (!started) {
                    ctx.artifacts.remove(pkg, kind)
                    unsupported("no_timer_start")
                }
                finishClockStart(a)
                return
            }
            val go = V.startControl(nodes()) ?: unsupported("no_stopwatch_start")
            val a = track(kind, BuiltinScenarioPacks.VOX_TEST_LABEL)
            pressSafe(go)
            finishClockStart(a)
        }

        suspend fun startTimerByIntent(tab: ClockTab): Boolean {
            if (!device.setTimer(pkg, TIMER_SECONDS, BuiltinScenarioPacks.VOX_TEST_LABEL)) return false
            settle(1_000L)
            awaitForeground()
            openClockTab(tab)
            val now = nodes()
            if (isRunning(now)) return true
            val go = V.startControl(now) ?: return false
            pressSafe(go)
            return true
        }

        /** Picks a duration or preset on the timer page, then presses start. */
        suspend fun startTimerInUi(): Boolean {
            pickTimerDuration()
            val go = V.startControl(nodes()) ?: return false
            pressSafe(go)
            return true
        }

        suspend fun pickTimerDuration() {
            val screen = nodes()
            V.timerPreset(screen)?.let {
                pressSafe(it)
                return
            }
            val wheels = V.pickers(screen)
            if (wheels.isEmpty() || !V.timerIsZero(screen)) return
            val index = if (wheels.size >= 2) wheels.size - 2 else 0
            repeat(TIMER_SECONDS / 60) {
                checkStop()
                val wheel = V.pickers(nodes()).getOrNull(index) ?: return
                if (!device.stepPicker(wheel, pkg, forward = true)) return
                settle(150L)
            }
        }

        /** True when a time readout changes on its own. */
        suspend fun isTicking(before: List<DistilledNode>): Boolean {
            val first = readouts(before)
            if (first.isEmpty()) return false
            settle(1_100L)
            val second = readouts(nodes())
            return second.isNotEmpty() && first != second && first.size == second.size
        }

        fun readouts(screen: List<DistilledNode>): List<String> =
            screen.mapNotNull { n -> V.label(n).takeIf { READOUT.containsMatchIn(it) } }

        suspend fun isRunning(screen: List<DistilledNode>): Boolean {
            val state = V.runState(screen)
            if (state == RunState.RUNNING) return true
            if (V.pauseControl(screen) == null && V.startControl(screen)?.let { V.roundButton(screen)?.id == it.id } == true) {
                return isTicking(screen)
            }
            return false
        }

        suspend fun finishClockStart(a: ScenarioArtifact) {
            step("verify")
            val screen = waitFor(4) { V.runState(it) == RunState.RUNNING }
            val check = V.verifyRunning(screen, true)
            val running = check.passed || isRunning(screen)
            if (running) {
                markVerified(a)
                verify(if (check.passed) check else Check(true, "clock_running"))
            } else {
                ctx.artifacts.remove(pkg, a.kind)
                fail(check.detail)
            }
        }

        suspend fun clockStop(kind: ScenarioArtifactKind, tab: ClockTab) {
            artifact(kind)
            step("stop")
            openClockTab(tab)
            val current = nodes()
            val pause = V.pauseControl(current) ?: V.roundButton(current)?.takeIf { isTicking(current) }
            pause?.let { pressSafe(it) }
            step("reset")
            val paused = nodes()
            val reset = V.resetControl(paused)
            if (reset != null) {
                pressSafe(reset)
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
            pressSafe(add)
            var picker = waitFor(4) { s -> s.any { it.editable } || V.searchControl(s) != null }
            var field = picker.firstOrNull { it.editable }
            if (field == null) {
                V.searchControl(picker)?.let { press(it) }
                picker = nodes()
                field = picker.firstOrNull { it.editable }
            }
            val search = field ?: fail("city_search_missing")
            if (!typeWithFallback(search, city)) fail("set_text_failed")
            val results = waitFor(6) { V.cityMatches(it, city).isNotEmpty() }
            val hit = V.cityMatches(results, city).firstOrNull() ?: fail("city_not_in_results")
            val a = track(ScenarioArtifactKind.WORLD_CITY, city)
            pressSafe(hit)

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
            val isCity = { n: DistilledNode ->
                val key = V.hay(n) + " " + V.norm(n.row)
                aliases.any { key.contains(it) }
            }
            checkStop()
            var selecting = device.longPress(hits.single(), pkg)
            if (selecting) {
                settle()
                val now = nodes()
                selecting = V.deleteControl(now) != null || V.selectionBoxes(now).isNotEmpty()
                if (!selecting) openClockTab(ClockTab.WORLD)
            }
            if (!selecting) {
                val edit = V.editModeControl(nodes()) ?: fail("long_click_failed")
                pressSafe(edit)
            }
            var screen = nodes()
            if (V.selectionHeaderCount(screen).let { it == null || it == 0 } &&
                V.selectionBoxes(screen).none { it.checked == true }
            ) {
                val city = V.cityMatches(screen, a.label).singleOrNull() ?: run {
                    back()
                    skip("artifact_unidentified")
                }
                val box = V.boxInRow(screen, city) ?: run {
                    back()
                    skip("artifact_unidentified")
                }
                pressSafe(box)
                screen = nodes()
            }
            if (!V.onlyOneSelected(screen, isCity)) {
                back()
                skip("artifact_unidentified")
            }
            val delete = V.deleteControl(screen) ?: run {
                back()
                fail("delete_control_missing")
            }
            press(delete, allowDelete = true)
            confirmDeleteIfAsked()
            step("verify")
            openClockTab(ClockTab.WORLD)
            val present = scanList { V.cityMatches(it, a.label).isNotEmpty() }
            verify(Check(!present, if (present) "city_still_present" else "city_removed"))
        }

        // ---- Communication ----

        suspend fun runSearch(query: String) {
            val screen = nodes()
            val control = V.searchControl(screen) ?: unsupported("no_search")
            // Gmail shows a placeholder search bar until it is tapped.
            if (!control.editable || pkg.equals(GMAIL, ignoreCase = true)) pressSafe(control)
            val opened = waitFor(6) { V.searchField(it) != null || it.any { n -> n.editable && !V.isComposeField(n) } }
            val field = searchInput(opened) ?: fail("search_field_missing")
            if (!typeWithFallback(field, query)) fail("set_text_failed")
            val typedScreen = waitFor(3) { s -> s.any { it.editable && V.norm(it.text).contains(V.norm(query)) } }
            val typed = typedScreen.firstOrNull { it.editable && V.norm(it.text).contains(V.norm(query)) }
                ?: fail("search_text_missing")
            typeWithFallback(typed, "")
        }

        fun searchInput(screen: List<DistilledNode>): DistilledNode? =
            V.searchField(screen) ?: screen.firstOrNull { it.editable && !V.isComposeField(it) }

        suspend fun typeWithFallback(node: DistilledNode, text: String): Boolean {
            checkStop()
            if (device.setText(node, pkg, text)) {
                settle(500L)
                return true
            }
            // Focus the field, then re-resolve the real EditText.
            if (!device.focus(node, pkg) && !V.isForbidden(node)) device.tap(node, pkg)
            settle(500L)
            val screen = nodes()
            val fresh = screen.firstOrNull { it.editable && !V.isComposeField(it) && overlapsSearch(it, node) }
                ?: searchInput(screen)
                ?: return false
            if (device.setText(fresh, pkg, text) || device.pasteText(fresh, pkg, text)) {
                settle(500L)
                return true
            }
            return false
        }

        fun overlapsSearch(a: DistilledNode, b: DistilledNode): Boolean {
            val at = a.top ?: return false
            val bt = b.top ?: return false
            return abs(at - bt) < 160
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
            var check = Check(false, "title_missing")
            for (attempt in 0 until PAGE_POLLS) {
                val screen = nodes()
                check = V.verifyPageTitle(screen)
                if (!check.passed) check = V.verifyPageTitle(device.pageEvidence(pkg))
                if (check.passed) break
                settle(600L)
            }
            verify(check)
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

        val strategy = MediaStartStrategy.forApp(pkg, item.categoryId)

        fun sessionPlaying(): Boolean = media?.sessionsFor(pkg)?.any { it.playing } == true

        fun isPlaying(screen: List<DistilledNode>): Boolean =
            strategy.pauseControl(screen) != null || sessionPlaying()

        suspend fun media() {
            step("open")
            openApp()
            step("play")
            if (isPlaying(nodes())) skip("already_in_use")
            val a = startMediaPlayback()
            val playing = waitFor(8) { isPlaying(it) }
            if (!isPlaying(playing)) fail("media_not_playing")
            markVerified(a)
            step("pause")
            val pause = strategy.pauseControl(nodes())
            if (pause != null) {
                pressSafe(pause)
            } else {
                val session = media?.sessionsFor(pkg)?.firstOrNull { it.playing }
                    ?: unsupported("no_pause_control")
                if (media?.pauseSession(session) != true) fail("media_not_paused")
                settle()
            }
            val paused = waitFor(4) { !isPlaying(it) }
            if (isPlaying(paused)) fail("media_not_paused")
            step("next")
            val next = V.nextControl(nodes())
            if (next == null || V.isForbidden(next) || V.isDeleteControl(next)) {
                closeStep(ScenarioRunStatus.UNSUPPORTED, "no_next_control")
                verify(Check(true, "media_ok"))
                return
            }
            pressSafe(next)
            verify(Check(true, "media_ok"))
        }

        /** Starts playback with the app's strategy; tracks the artifact before pressing. */
        suspend fun startMediaPlayback(): ScenarioArtifact {
            VoxDebugLog.i(TAG, "media start strategy=${strategy.name}")
            val visited = mutableSetOf<String>()
            var screen = nodes()
            if (strategy.name != "generic" && strategy.playControl(screen) == null) {
                val preferred = strategy.tabs.first()
                val onPreferred = screen.any { n ->
                    V.labels(n).any { V.tabHead(it) == preferred } && V.isTabSelected(n)
                }
                val tab = if (onPreferred) null else strategy.tab(screen)
                if (tab != null) {
                    visited += strategy.tabKey(tab)
                    pressSafe(tab)
                    screen = nodes()
                    if (isPlaying(screen)) return track(ScenarioArtifactKind.MEDIA, "media")
                }
            }
            var target = strategy.playControl(screen) ?: strategy.playableItem(screen)
            while (target == null && visited.size < 3) {
                val tab = strategy.tab(screen, visited) ?: break
                visited += strategy.tabKey(tab)
                pressSafe(tab)
                screen = nodes()
                if (isPlaying(screen)) return track(ScenarioArtifactKind.MEDIA, "media")
                target = strategy.playControl(screen) ?: strategy.playableItem(screen)
            }
            val first = target ?: unsupported("no_play_control")
            val a = track(ScenarioArtifactKind.MEDIA, "media")
            pressSafe(first)
            // An album, playlist or video page may need one more press.
            repeat(2) {
                val now = waitFor(3) { isPlaying(it) }
                if (isPlaying(now)) return a
                val follow = strategy.playControl(now)
                    ?: strategy.playableItem(now)?.takeIf { V.label(it) != V.label(first) }
                    ?: return a
                pressSafe(follow)
            }
            return a
        }

        suspend fun mediaCleanup() {
            artifact(ScenarioArtifactKind.MEDIA)
            step("pause")
            openApp()
            strategy.pauseControl(nodes())?.let { pressSafe(it) }
            media?.sessionsFor(pkg)?.firstOrNull { it.playing }?.let { media.pauseSession(it) }
            val screen = waitFor(4) { !isPlaying(it) }
            val still = isPlaying(screen)
            verify(Check(!still, if (still) "media_still_playing" else "media_paused"))
        }

        suspend fun mediaNotificationControls() {
            val bridge = media ?: unsupported("no_media_bridge")
            step("open")
            openApp()
            step("play")
            if (isPlaying(nodes())) skip("already_in_use")
            val musicBefore = bridge.isMusicActive()
            val a = startMediaPlayback()
            val playingUi = waitFor(8) { isPlaying(it) }
            if (!isPlaying(playingUi) && (musicBefore || !bridge.isMusicActive())) {
                fail("media_not_playing")
            }
            markVerified(a)
            closeStep(ScenarioRunStatus.PASSED, null)

            // Optional lock-screen check: never lock; skip when unlocked.
            if (bridge.isDeviceLocked()) {
                VoxDebugLog.i(TAG, "lock_screen media check skipped (optional)")
            }

            val nc = MediaNotificationControlsRunner(bridge).run(pkg)
            val recorded = nc.steps.associateBy { it.id }
            for (id in SHADE_STEPS) {
                val r = recorded[id]
                steps += if (r != null) {
                    ScenarioStepResult(id, shadeStatus(r.outcome), r.reason.ifBlank { null })
                } else {
                    ScenarioStepResult(id, ScenarioRunStatus.SKIPPED, nc.reason)
                }
            }
            when (nc.outcome) {
                MediaNotificationControlsRunner.Outcome.PASSED ->
                    verify(Check(true, nc.reason.ifBlank { "media_notification_ok" }))
                MediaNotificationControlsRunner.Outcome.UNSUPPORTED,
                MediaNotificationControlsRunner.Outcome.SKIPPED,
                -> unsupported(nc.reason.ifBlank { "package_notification_unmatched" })
                MediaNotificationControlsRunner.Outcome.FAILED ->
                    fail(nc.reason.ifBlank { "shade_controls_failed" })
            }
        }

        fun shadeStatus(o: MediaNotificationControlsRunner.Outcome): ScenarioRunStatus = when (o) {
            MediaNotificationControlsRunner.Outcome.PASSED -> ScenarioRunStatus.PASSED
            MediaNotificationControlsRunner.Outcome.UNSUPPORTED -> ScenarioRunStatus.UNSUPPORTED
            MediaNotificationControlsRunner.Outcome.FAILED -> ScenarioRunStatus.FAILED
            MediaNotificationControlsRunner.Outcome.SKIPPED -> ScenarioRunStatus.SKIPPED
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
        private val READOUT = Regex("""\d{1,2}:\d{2}""")
        private const val GMAIL = "com.google.android.gm"
        private const val PAGE_POLLS = 20
        private val SHADE_STEPS = listOf("shade", "pause", "play_notif", "pause_again", "dismiss")
        const val XIAOMI_CLOCK = "com.android.deskclock"
    }
}
