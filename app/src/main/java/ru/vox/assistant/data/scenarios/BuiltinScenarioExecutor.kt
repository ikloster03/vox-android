package ru.vox.assistant.data.scenarios

import kotlin.math.abs
import ru.vox.assistant.data.defaultapps.VoxBuiltInApps
import ru.vox.assistant.data.mediacleanup.MediaCleanupDevice
import ru.vox.assistant.data.mediacleanup.MediaNotificationControlsRunner
import ru.vox.assistant.data.mediacleanup.profile.MediaControlsStrategyFactory
import ru.vox.assistant.data.scenarios.profile.BaseClockStrategy
import ru.vox.assistant.data.scenarios.profile.ClockStrategyFactory
import ru.vox.assistant.data.scenarios.profile.DeviceRomProfile
import ru.vox.assistant.data.scenarios.profile.ScenarioProfileReport
import ru.vox.assistant.data.scenarios.profile.ScenarioStrategySelector
import ru.vox.assistant.data.scenarios.profile.ScenarioStrategyTier
import ru.vox.assistant.data.scenarios.profile.StrategyDomain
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
import ru.vox.core.data.scenarios.ScenarioLeftoverKinds
import ru.vox.core.data.scenarios.ScenarioLeftoverStore

/** Records successful builtin UI steps for ActionMemory. */
interface ScenarioRecipeSink {
    fun begin(query: String, packageName: String, appLabel: String)
    fun click(node: DistilledNode)
    suspend fun finish(success: Boolean)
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
    /** Production wiring passes the detected profile. */
    private val profile: DeviceRomProfile = DeviceRomProfile.VERIFIED,
    private val leftovers: ScenarioLeftoverStore = InMemoryScenarioLeftoverStore(),
    /** Runs a prompt through the normal agent path; used by the generic strategy only. */
    private val agentFallback: (suspend (ScenarioQueueBuilder.QueueItem, ScenarioBatchSession.RunContext, String) -> ScenarioResult)? = null,
) {
    private val mediaControlsStrategy = MediaControlsStrategyFactory.create(profile)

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
        val result = ScenarioResult(
                scenarioId = def.id,
                categoryId = item.categoryId,
                packageName = item.packageName,
                appLabel = item.appLabel,
                status = status,
                steps = run.steps + remaining,
                verifierDetail = run.verifier,
                error = error,
                leftover = run.leftoverCode,
                diag = if (status != ScenarioRunStatus.PASSED) run.lastDiag else null,
        )
        return ScenarioProfileReport.stamp(withAgentFallback(item, ctx, result), profile)
    }

    /** Generic strategy: retry a missing control of a read-only scenario through the agent. */
    private suspend fun withAgentFallback(
        item: ScenarioQueueBuilder.QueueItem,
        ctx: ScenarioBatchSession.RunContext,
        result: ScenarioResult,
    ): ScenarioResult {
        val fallback = agentFallback ?: return result
        val def = item.scenario.definition
        if (ctx.isCleanup || def.artifact != null || def.id !in AGENT_FALLBACK_IDS) return result
        if (result.status != ScenarioRunStatus.FAILED && result.status != ScenarioRunStatus.UNSUPPORTED) return result
        if (ScenarioProfileReport.tierFor(profile, result) != ScenarioStrategyTier.GENERIC) return result
        if (ctx.isStopRequested()) return result
        val prompt = if (ctx.localeIsRu) {
            "В приложении ${item.appLabel}: ${def.title(true)}. Ничего не отправляй, не удаляй и не изменяй."
        } else {
            "In ${item.appLabel}: ${def.title(false)}. Do not send, delete or change anything."
        }
        val safeCtx = ScenarioBatchSession.RunContext(ctx.artifacts, ctx.isStopRequested, ctx.localeIsRu)
        val agent = fallback(item, safeCtx, prompt)
        val screen = device.read()
        val check = if (agent.status == ScenarioRunStatus.PASSED &&
            screen.packageName.equals(item.packageName, ignoreCase = true)
        ) {
            when (def.id) {
                "calendar.open_today" -> V.verifyCalendar(screen.nodes)
                "weather.read_temperature" -> V.verifyTemperature(screen.nodes)
                else -> V.verifyContent(screen.nodes)
            }
        } else {
            Check(false, "agent_fallback_failed")
        }
        val step = ScenarioStepResult(
            "agent_fallback",
            if (check.passed) ScenarioRunStatus.PASSED else ScenarioRunStatus.FAILED,
            check.detail,
        )
        return if (check.passed) {
            result.copy(
                status = ScenarioRunStatus.PASSED,
                error = null,
                verifierDetail = check.detail,
                steps = result.steps + step,
            )
        } else {
            result.copy(steps = result.steps + step)
        }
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
        /** Wire leftover override for cleanup (e.g. alarm_disabled). */
        var leftoverCode: String? = null
        var completed = false
        var recording = false
        private val flap = ToggleFlapGuard()
        val clockStrategy = ClockStrategyFactory.create(profile, pkg)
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
            if (id.startsWith("clocks.") && ctx.cleanLeftovers && !ctx.isCleanup &&
                ctx.artifacts.claimOnce("clocks:$pkg")
            ) {
                cleanClockLeftovers()
            }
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
                else -> unsupported(
                    if (ScenarioStrategySelector.needsCalibrationOnFailure(
                            ScenarioStrategySelector.tierFor(profile, StrategyDomain.DEVICE),
                        )
                    ) {
                        ScenarioStrategySelector.PROFILE_UNVERIFIED
                    } else {
                        "no_routine"
                    },
                )
            }
        }

        // ---- Clock navigation ----

        /** Privacy-safe clock surface tokens for the scenario report (never labels/text). */
        fun clockDiag(screen: List<DistilledNode>, state: RunState? = null): String {
            val tabs = ClockTab.entries.count { V.clockTab(screen, it) != null }
            val selected = ClockTab.entries.count { V.clockTab(screen, it)?.let(V::isTabSelected) == true }
            val ids = screen.mapNotNull { it.viewId?.substringAfterLast('/')?.takeIf { id -> id.isNotEmpty() } }
                .distinct().take(8).joinToString(",")
            val classes = screen.mapNotNull { it.cls?.substringAfterLast('.')?.takeIf { c -> c.isNotEmpty() } }
                .distinct().take(6).joinToString(",")
            val sel = clockStrategy.inSelectionMode(screen)
            val parts = mutableListOf(
                "tabs=$tabs",
                "selected=$selected",
                "selection=${if (sel) "yes" else "no"}",
                "alarms=${V.alarmTimes(screen).size}",
                "ids=$ids",
                "cls=$classes",
            )
            if (state != null) parts += "clock_state=${state.name.lowercase()}"
            return parts.joinToString(";")
        }

        var lastDiag: String? = null

        fun rememberDiag(screen: List<DistilledNode>, state: RunState? = null) {
            lastDiag = clockDiag(screen, state)
        }

        suspend fun dismissClockChrome(screen: List<DistilledNode>): Boolean {
            if (clockStrategy.inSelectionMode(screen)) {
                leaveSelection()
                return true
            }
            val tabStrip = ClockTab.entries.any { V.clockTab(screen, it) != null }
            // Alarm editor has pickers but no clock tab strip. Timer idle also has pickers —
            // never treat that as an editor when tabs are visible.
            if (V.looksLikeAlarmEditor(screen) && !tabStrip) {
                leaveSubScreen(screen)
                return true
            }
            val dialogish = screen.any { n ->
                V.viewId(n).contains("dialog") || V.norm(n.cls).contains("dialog") ||
                    V.labels(n).any { l -> l.contains("разрешить") || l.contains("allow") }
            }
            if (dialogish && !tabStrip) {
                val cancel = V.cancelControl(screen) ?: clockStrategy.cancelSelection(screen)
                if (cancel != null && cancel.clickable) pressSafe(cancel) else back()
                return true
            }
            return false
        }

        suspend fun openClockTab(tab: ClockTab) {
            openApp()
            var screen = nodes()
            var attempts = 0
            while (attempts < 4) {
                if (dismissClockChrome(screen)) {
                    settle(500L)
                    openApp()
                    screen = nodes()
                    attempts++
                    continue
                }
                val anyTab = ClockTab.entries.any { V.clockTab(screen, it) != null }
                val target = V.clockTab(screen, tab)
                // When the target tab is present and not known selected — tap it.
                // Content-only recognition only when no tab strip is visible.
                if (target != null) {
                    if (V.isTabSelected(target)) {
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
                    val again = V.clockTab(after, tab)
                    if (again != null && V.isTabSelected(again)) return
                    if (V.clockPageShows(after, tab) &&
                        ClockTab.entries.none { t ->
                            t != tab && V.clockTab(after, t)?.let(V::isTabSelected) == true
                        }
                    ) {
                        return
                    }
                    val otherSelected = ClockTab.entries.any { t ->
                        t != tab && V.clockTab(after, t)?.let(V::isTabSelected) == true
                    }
                    if (!clicked || otherSelected) {
                        if (again != null && device.tap(again, pkg)) {
                            settle()
                            val latest = nodes()
                            if (V.clockTab(latest, tab)?.let(V::isTabSelected) == true) return
                            if (V.clockPageShows(latest, tab)) return
                        } else if (!clicked) {
                            fail("click_failed")
                        }
                    }
                } else if (!anyTab && V.clockPageShows(screen, tab)) {
                    return
                }
                // Tabs missing: back out and relaunch. Tab strip visible but target missing:
                // wait for layout — never Back (that would leave Clock entirely).
                val latest = nodes()
                val stripVisible = ClockTab.entries.any { V.clockTab(latest, it) != null }
                if (!stripVisible) {
                    leaveSubScreen(latest)
                    settle(400L)
                    openApp()
                    settle(700L)
                    screen = nodes()
                } else {
                    settle(500L)
                    screen = nodes()
                }
                attempts++
            }
            rememberDiag(nodes())
            unsupported("no_${tab.name.lowercase()}_tab")
        }

        suspend fun leaveSubScreen(screen: List<DistilledNode>) {
            val cancel = V.cancelControl(screen) ?: clockStrategy.cancelSelection(screen)
            if (cancel != null && cancel.clickable) press(cancel) else back()
        }

        suspend fun openAlarmList() {
            openApp()
            var first = nodes()
            if (dismissClockChrome(first)) {
                settle(500L)
                openApp()
                first = nodes()
            }
            // Already on the alarm list: tabless or content-visible.
            if (V.clockPageShows(first, ClockTab.ALARM) && !V.looksLikeAlarmEditor(first) &&
                !clockStrategy.inSelectionMode(first)
            ) {
                return
            }
            val tabless = ClockTab.entries.none { V.clockTab(first, it) != null }
            if (tabless && V.alarmTimes(first).isNotEmpty() && !V.looksLikeAlarmEditor(first)) return
            openClockTab(ClockTab.ALARM)
            val screen = nodes()
            if (V.looksLikeAlarmEditor(screen) || clockStrategy.inSelectionMode(screen)) {
                dismissClockChrome(screen)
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

        /** Removes test leftovers from earlier runs before the Clock pack starts. */
        suspend fun cleanClockLeftovers() {
            try {
                if (ScenarioArtifactKind.ALARM in ctx.confirmedKinds) cleanStaleAlarms()
                // Stale cities from earlier runs: clean whenever deletes were confirmed for the
                // batch and the leftover store still holds a city (even if this pack has no
                // world-clock scenario — confirmedKinds may omit WORLD_CITY).
                val staleCities = leftovers.list(pkg, ScenarioLeftoverKinds.WORLD_CITY)
                if (staleCities.isNotEmpty() &&
                    (ScenarioArtifactKind.WORLD_CITY in ctx.confirmedKinds || ctx.cleanLeftovers)
                ) {
                    cleanStaleCities()
                }
            } catch (halt: Halt) {
                if (halt.code == "stopped") throw halt
                VoxDebugLog.w(TAG, "leftover cleanup stopped: ${halt.code}")
            }
        }

        suspend fun cleanStaleAlarms() {
            val label = BuiltinScenarioPacks.VOX_TEST_LABEL
            repeat(MAX_STALE_ALARMS) {
                openAlarmList()
                var card: V.AlarmCard? = null
                scanList { screen ->
                    val candidates = clockStrategy.alarmCards(screen, label, null)
                    if (candidates.size > 1) fail("alarm_ambiguous")
                    card = candidates.singleOrNull()
                    card != null
                }
                val stale = card ?: return
                VoxDebugLog.i(TAG, "removing stale test alarm")
                val a = ScenarioArtifact(ScenarioArtifactKind.ALARM, pkg, label, device.nowMs(), timeHhMm = stale.time)
                if (clockStrategy.selectionModeDelete) {
                    deleteViaSelectionMode(stale.body, label, stale.time)
                } else {
                    val time = stale.time ?: return
                    val screen = nodes()
                    val sw = V.alarmMatches(screen, time, label).singleOrNull() ?: return
                    deleteAlarmViaEditorOrSelection(a, screen, sw, time)
                }
                openAlarmList()
                val time = stale.time
                if (time != null && scanList { clockStrategy.alarmCards(it, label, time).isNotEmpty() }) {
                    fail("stale_alarm_still_present")
                }
            }
        }

        suspend fun cleanStaleCities() {
            for (city in leftovers.list(pkg, ScenarioLeftoverKinds.WORLD_CITY)) {
                openClockTab(ClockTab.WORLD)
                var hits = emptyList<DistilledNode>()
                scanList { s ->
                    hits = V.cityMatches(s, city)
                    hits.isNotEmpty()
                }
                if (hits.isEmpty()) {
                    leftovers.remove(pkg, ScenarioLeftoverKinds.WORLD_CITY, city)
                    continue
                }
                if (hits.size != 1) continue
                VoxDebugLog.i(TAG, "removing leftover test city")
                removeCity(city, hits.single())
                openClockTab(ClockTab.WORLD)
                if (scanList { V.cityMatches(it, city).isNotEmpty() }) fail("city_still_present")
                leftovers.remove(pkg, ScenarioLeftoverKinds.WORLD_CITY, city)
            }
        }

        // ---- Alarm ----

        suspend fun alarmCreate() {
            val label = BuiltinScenarioPacks.VOX_TEST_LABEL
            step("open")
            openAlarmList()
            step("precheck")
            val taken = mutableSetOf<String>()
            var beforeKeys = emptySet<String>()
            val exists = scanList { screen ->
                taken += V.alarmTimes(screen)
                beforeKeys = beforeKeys + V.alarmFingerprints(screen)
                V.hasAlarmLabel(screen, label)
            }
            if (exists) skip("artifact_already_exists")
            val minutes = V.freeAlarmTime(
                device.localMinutes() + BuiltinScenarioPacks.ALARM_OFFSET_MINUTES,
                taken,
            ) ?: skip("no_free_time")
            val time = V.formatTime(minutes)

            step("create")
            // Snapshot + intended time stay on the artifact even when create fails mid-way.
            val a = ScenarioArtifact(
                ScenarioArtifactKind.ALARM, pkg, label, device.nowMs(),
                timeHhMm = time, preCreateKeys = beforeKeys,
            )
            ctx.artifacts.put(a)
            val m = ((minutes % 1440) + 1440) % 1440
            if (clockStrategy.preferUi && createAlarmViaFab(a, m, label)) {
                // Created through the system Clock editor.
            } else if (device.setAlarm(pkg, m / 60, m % 60, label)) {
                settle(1_200L)
                awaitForeground()
                val after = nodes()
                if (V.looksLikeAlarmEditor(after)) {
                    if (!V.hasAlarmLabel(after, label)) {
                        val field = after.firstOrNull { it.editable && !isPickerInput(it) }
                        if (field == null) {
                            logAlarmEditorDiagnostics(after)
                            // Intent may already have created a card; leave it for snapshot cleanup.
                            val save = V.saveControl(after)
                            if (save != null) pressSafe(save) else leaveSubScreen(after)
                            fail("alarm_label_missing")
                        } else {
                            type(field, label)
                        }
                    }
                    if (!V.hasAlarmLabel(nodes(), label)) {
                        logAlarmEditorDiagnostics(nodes())
                        val save = V.saveControl(nodes())
                        if (save != null) pressSafe(save)
                        fail("alarm_label_missing")
                    }
                    val save = V.saveControl(nodes()) ?: fail("alarm_save_missing")
                    pressSafe(save)
                }
            } else if (clockStrategy.preferUi || !createAlarmViaFab(a, m, label)) {
                ctx.artifacts.remove(pkg, ScenarioArtifactKind.ALARM)
                unsupported("set_alarm_unsupported")
            }

            step("verify")
            openAlarmList()
            val (screen, hits) = findAlarm(a)
            if (hits.isEmpty()) {
                logAlarmListDiagnostics(screen)
                verifier = "alarm_not_found"
                fail("alarm_not_found")
            }
            val check = V.verifyAlarm(screen, time, label, desired = true)
            if (!check.passed) logAlarmListDiagnostics(screen)
            if (hits.size == 1) markVerified(a)
            verify(check)
        }

        /** Privacy-safe editor dump: ids, classes, editable/checked — never user text. */
        fun logAlarmEditorDiagnostics(screen: List<DistilledNode>) {
            val lines = screen.filter { it.editable || V.looksLikeAlarmEditor(listOf(it)) || it.clickable }
                .take(20)
                .map { n ->
                    "id=${n.viewId ?: "-"} cls=${n.cls ?: "-"} edit=${n.editable} " +
                        "chk=${n.checked} size=${V.width(n)}x${V.height(n)}"
                }
            VoxDebugLog.w(TAG, "alarm editor diagnostics: ${lines.joinToString("; ")}")
        }

        /** Privacy-safe alarm list dump after create/verify — never label text. */
        fun logAlarmListDiagnostics(screen: List<DistilledNode>) {
            val lines = screen.filter {
                it.clickable || it.checked != null || V.viewId(it).contains("alarm")
            }.take(24).map { n ->
                "id=${n.viewId ?: "-"} cls=${n.cls ?: "-"} chk=${n.checked} " +
                    "size=${V.width(n)}x${V.height(n)} top=${n.top}"
            }
            VoxDebugLog.w(TAG, "alarm list diagnostics: ${lines.joinToString("; ")}")
        }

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
                val row = V.findContains(
                    screen,
                    listOf(
                        "описание", "название", "метка", "подпись", "label", "name", "remark",
                        "примечание", "note", "tag",
                    ),
                ) ?: run {
                    logAlarmEditorDiagnostics(screen)
                    return false
                }
                if (V.isForbidden(row) || V.isDeleteControl(row)) return false
                if (!device.click(row, pkg) && !device.tap(row, pkg)) return false
                settle()
                screen = waitFor(3) { s -> s.any { it.editable && !isPickerInput(it) } }
                field = screen.firstOrNull { it.editable && !isPickerInput(it) } ?: run {
                    logAlarmEditorDiagnostics(screen)
                    return false
                }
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
            settle(400L)
            val after = nodes()
            if (V.hasAlarmLabel(after, label)) return true
            // Some editors keep the value only on the editable node until save.
            val typed = after.any { it.editable && V.norm(it.text) == V.norm(label) }
            if (!typed) logAlarmEditorDiagnostics(after)
            return typed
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

        /** The single alarm card carrying the artifact's label and time, or snapshot diff. */
        suspend fun uniqueCard(a: ScenarioArtifact): Pair<List<DistilledNode>, V.AlarmCard> {
            openAlarmList()
            val times = listOfNotNull(a.timeHhMm, a.alternateTimeHhMm).distinct()
            var screen = emptyList<DistilledNode>()
            var cards = emptyList<V.AlarmCard>()
            scanList { s ->
                cards = times.flatMap { clockStrategy.alarmCards(s, a.label, it) }.distinctBy { it.body.id }
                if (cards.isEmpty() && a.preCreateKeys.isNotEmpty()) {
                    cards = times.flatMap { V.newAlarmCards(s, a.preCreateKeys, it, a.label) }
                        .distinctBy { it.body.id }
                }
                screen = s
                cards.isNotEmpty()
            }
            return screen to (cards.singleOrNull() ?: skip("artifact_unidentified"))
        }

        /**
         * Identifies the run-created alarm for cleanup: exact label first, else the
         * single new fingerprint at the intended time versus [ScenarioArtifact.preCreateKeys].
         * Returns null when the diff is empty or ambiguous — never deletes then.
         */
        suspend fun identifyRunAlarm(a: ScenarioArtifact): Pair<List<DistilledNode>, V.AlarmCard>? {
            openAlarmList()
            val time = a.timeHhMm ?: return null
            var screen = emptyList<DistilledNode>()
            var cards = emptyList<V.AlarmCard>()
            scanList { s ->
                cards = clockStrategy.alarmCards(s, a.label, time)
                if (cards.isEmpty() && a.preCreateKeys.isNotEmpty()) {
                    cards = V.newAlarmCards(s, a.preCreateKeys, time, a.label)
                }
                screen = s
                cards.isNotEmpty()
            }
            return cards.singleOrNull()?.let { screen to it }
        }

        suspend fun openAlarmEditor(a: ScenarioArtifact, card: V.AlarmCard) {
            val time = card.time ?: skip("artifact_unidentified")
            checkStop()
            if (!device.click(card.body, pkg) && !device.tap(card.body, pkg)) fail("click_failed")
            settle()
            var editor = waitFor(4) { V.looksLikeAlarmEditor(it) || V.deleteControl(it) != null }
            if (!V.looksLikeAlarmEditor(editor) && V.deleteControl(editor) == null && clockStrategy.preferUi) {
                val (_, again) = uniqueCard(a)
                if (device.tap(again.body, pkg)) {
                    settle()
                    editor = waitFor(4) { V.looksLikeAlarmEditor(it) || V.deleteControl(it) != null }
                }
            }
            if (V.hasAlarmLabel(editor, a.label)) return
            if (clockStrategy.trustEditorTime && editorShows(editor, time)) return
            if (V.looksLikeAlarmEditor(editor)) leaveSubScreen(editor)
            skip("artifact_unidentified")
        }

        fun editorShows(editor: List<DistilledNode>, time: String): Boolean {
            if (!V.looksLikeAlarmEditor(editor)) return false
            val minutes = V.parseTime(time) ?: return false
            val hour = V.hourPicker(editor)?.let { V.pickerValue(it, editor) }
            val minute = V.minutePicker(editor)?.let { V.pickerValue(it, editor) }
            return hour == minutes / 60 && minute == minutes % 60
        }

        suspend fun alarmEdit() {
            val a = verifiedArtifact(ScenarioArtifactKind.ALARM)
            step("find")
            val (screen, card) = uniqueCard(a)
            val oldTime = a.timeHhMm ?: skip("artifact_unidentified")
            val old = V.parseTime(oldTime) ?: skip("artifact_unidentified")
            val sw = card.members.firstOrNull { ToggleSetPolicy.isToggleLike(it) }
                ?: V.alarmMatches(screen, oldTime, a.label).singleOrNull()
            val shift = BuiltinScenarioPacks.ALARM_EDIT_SHIFT_MINUTES
            // Stay inside the hour so only the minute wheel has to move.
            val delta = if (old % 60 + shift < 60) shift else -shift
            val newTime = V.formatTime(old + delta)
            if (newTime in V.alarmTimes(screen)) skip("no_free_time")

            step("edit")
            openAlarmEditor(a, card)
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
            val desired = sw?.let(ToggleSetPolicy::resolveChecked) ?: true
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
            val identified = identifyRunAlarm(a)
            if (identified == null) {
                openAlarmList()
                val stillLabel = scanList { V.hasAlarmLabel(it, a.label) }
                if (!stillLabel && !a.verified && ctx.isCleanup) {
                    // Ambiguous or absent: never delete; if nothing labelled remains, treat as clean.
                    val time = a.timeHhMm
                    val ambiguous = time != null && a.preCreateKeys.isNotEmpty() &&
                        scanList { V.newAlarmCards(it, a.preCreateKeys, time, a.label).size != 1 &&
                            V.alarmFingerprints(it).any { key ->
                                key.substringBefore('|') == ToggleSetPolicy.normalizeTime(time)
                            }
                        }
                    if (ambiguous) {
                        leftoverCode = "alarm_enabled"
                        fail("alarm_ambiguous_diff")
                    }
                    verify(Check(true, "nothing_to_clean"))
                    return
                }
                if (ctx.isCleanup) {
                    leftoverCode = "alarm_enabled"
                    fail("artifact_unidentified")
                }
                skip("artifact_unidentified")
            }
            val (screen, card) = identified
            val time = card.time ?: a.timeHhMm ?: skip("artifact_unidentified")
            if (clockStrategy.selectionModeDelete) {
                requireDeletable(a, 1)
                step("delete")
                val deleted = try {
                    val labelForMatch = a.label.ifBlank { BuiltinScenarioPacks.VOX_TEST_LABEL }
                    val unlabeled = a.preCreateKeys.isNotEmpty() &&
                        !card.members.any { V.matchesAlarmLabel(it, labelForMatch) }
                    deleteViaSelectionMode(card.body, labelForMatch, time, allowUnlabeledAtTime = unlabeled)
                    true
                } catch (halt: Halt) {
                    when (halt.code) {
                        "stopped" -> throw halt
                        // Wrong selection: never toggle a card we are not sure is ours.
                        "selection_incorrect" -> {
                            leftoverCode = "alarm_enabled"
                            throw halt
                        }
                        else -> {
                            VoxDebugLog.w(TAG, "selection delete failed: ${halt.code}")
                            false
                        }
                    }
                }
                if (!deleted) {
                    disableRunAlarmOrLeftover(a)
                    return
                }
            } else {
                val sw = card.members.firstOrNull { ToggleSetPolicy.isToggleLike(it) }
                    ?: V.alarmMatches(screen, time, a.label).singleOrNull()
                    ?: run {
                        if (ctx.isCleanup) {
                            disableRunAlarmOrLeftover(a)
                            return
                        }
                        skip("artifact_unidentified")
                    }
                requireDeletable(a, 1)
                step("delete")
                deleteAlarmViaEditorOrSelection(a, screen, sw, time)
            }

            step("verify")
            openAlarmList()
            val stillThere = scanList {
                V.hasAlarmLabel(it, a.label) ||
                    (a.preCreateKeys.isNotEmpty() && V.newAlarmCards(it, a.preCreateKeys, time, a.label).isNotEmpty())
            }
            if (stillThere && ctx.isCleanup) {
                disableRunAlarmOrLeftover(a)
                return
            }
            verify(Check(!stillThere, if (stillThere) "alarm_still_present" else "alarm_deleted"))
        }

        /**
         * Re-identify after leaving selection because the list may have changed.
         * Report alarm_disabled only after re-reading the uniquely identified switch.
         */
        suspend fun disableRunAlarmOrLeftover(a: ScenarioArtifact) {
            step("disable")
            leaveSelection()
            val sw = identifyRunAlarm(a)?.second?.members?.singleOrNull { ToggleSetPolicy.isToggleLike(it) }
            if (sw == null) {
                leftoverCode = "alarm_enabled"
                fail("alarm_enabled")
            }
            ToggleSetPolicy.execute(
                target = sw,
                desired = false,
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
            val off = identifyRunAlarm(a)?.let { (_, c) ->
                c.members.singleOrNull { ToggleSetPolicy.isToggleLike(it) }
                    ?.let { ToggleSetPolicy.resolveChecked(it) == false }
            } == true
            leftoverCode = if (off) "alarm_disabled" else "alarm_enabled"
            verifier = leftoverCode
            // Cleanup reports leftover via leftoverCode; status stays FAILED so batch errors.
            fail(leftoverCode!!)
        }

        suspend fun deleteAlarmViaEditorOrSelection(
            a: ScenarioArtifact,
            screen: List<DistilledNode>,
            sw: DistilledNode,
            time: String,
        ) {
            val body = V.alarmRowBody(screen, sw, time, a.label) ?: skip("artifact_unidentified")
            press(body)
            val opened = waitFor(4) { V.deleteControl(it) != null || V.looksLikeAlarmEditor(it) }
            val delete = V.deleteControl(opened)
            if (delete != null) {
                if (!V.hasAlarmLabel(opened, a.label)) {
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
                    V.matchesAlarmLabel(n, a.label)
                }
            }
        }

        /** Inline delete on an expanded card must sit right below the labelled row. */
        fun inlineDeleteBelongs(screen: List<DistilledNode>, delete: DistilledNode, label: String): Boolean {
            if (V.matchesAlarmLabel(delete, label)) return true
            val deletes = screen.count { V.isDeleteControl(it) }
            if (deletes != 1) return false
            val anchor = screen.firstOrNull { V.matchesAlarmLabel(it, label) } ?: return false
            val top = delete.top ?: return false
            val anchorTop = anchor.top ?: return false
            if (top < anchorTop) return false
            return screen.none { n ->
                ToggleSetPolicy.isToggleLike(n) && ToggleSetPolicy.timeOf(n) != null &&
                    (n.top ?: 0) > anchorTop + 1 && (n.top ?: 0) < top &&
                    !V.matchesAlarmLabel(n, label)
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

        /** Long-presses [target] until selection mode opens; returns the selection screen. */
        suspend fun enterSelection(target: DistilledNode): List<DistilledNode>? {
            checkStop()
            if (device.longClick(target, pkg)) {
                settle()
                val screen = waitFor(2) { clockStrategy.inSelectionMode(it) }
                if (clockStrategy.inSelectionMode(screen)) return screen
                if (V.looksLikeAlarmEditor(screen)) return null
            }
            checkStop()
            if (!device.longPressGesture(target, pkg)) return null
            settle()
            val screen = waitFor(3) { clockStrategy.inSelectionMode(it) }
            return screen.takeIf { clockStrategy.inSelectionMode(it) }
        }

        suspend fun leaveSelection() {
            val screen = nodes()
            if (!clockStrategy.inSelectionMode(screen)) return
            val cancel = clockStrategy.cancelSelection(screen)
            if (cancel != null) pressSafe(cancel) else back()
            if (clockStrategy.inSelectionMode(nodes())) back()
        }

        suspend fun deleteViaSelectionMode(
            target: DistilledNode,
            label: String,
            time: String?,
            allowUnlabeledAtTime: Boolean = false,
        ) {
            val screen = enterSelection(target) ?: fail("selection_mode_missing")
            val wanted = time?.let { ToggleSetPolicy.normalizeTime(it) }
            val ok = clockStrategy.selectionIsArtifact(screen) { n ->
                val t = ToggleSetPolicy.timeOf(n)
                val timeOk = wanted == null || t == null || t == wanted
                if (!timeOk) return@selectionIsArtifact false
                if (V.matchesAlarmLabel(n, label)) return@selectionIsArtifact true
                if (!allowUnlabeledAtTime || wanted == null) return@selectionIsArtifact false
                // Snapshot-identified card: time matches and no foreign custom label on the row.
                val members = V.cardMembers(screen, n)
                members.none { m ->
                    val custom = V.customAlarmLabelOf(m) ?: return@none false
                    V.norm(custom) != V.norm(label)
                } && (t == wanted || members.any { ToggleSetPolicy.timeOf(it) == wanted })
            }
            if (!ok) {
                leaveSelection()
                fail("selection_incorrect")
            }
            val delete = clockStrategy.selectionDelete(screen) ?: run {
                leaveSelection()
                fail("delete_control_missing")
            }
            press(delete, allowDelete = true)
            confirmDeleteIfAsked()
            if (clockStrategy.inSelectionMode(nodes())) leaveSelection()
        }

        suspend fun selectAndDelete(target: DistilledNode, isArtifact: (DistilledNode) -> Boolean) {
            checkStop()
            if (!device.longClick(target, pkg)) fail("long_click_failed")
            settle()
            val screen = nodes()
            if (!clockStrategy.selectionIsArtifact(screen, isArtifact)) {
                back()
                skip("artifact_unidentified")
            }
            val delete = clockStrategy.selectionDelete(screen) ?: run {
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
            val state = clockStrategy.runState(screen)
            if (state == RunState.RUNNING || state == RunState.PAUSED) skip("already_in_use")
            if (kind == ScenarioArtifactKind.TIMER && state == RunState.UNKNOWN &&
                (clockStrategy.resetControl(screen) != null || V.deleteControl(screen) != null)
            ) {
                skip("already_in_use")
            }
            if (isTicking(screen)) skip("already_in_use")
            idleScreen = nodes()

            if (kind == ScenarioArtifactKind.TIMER) {
                val a = track(kind, BuiltinScenarioPacks.VOX_TEST_LABEL)
                val uiFirst = clockStrategy.preferUi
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
            BaseClockStrategy.logCandidates(screen)
            val go = clockStrategy.stopwatchStart(nodes()) ?: unsupported("no_stopwatch_start")
            val a = track(kind, BuiltinScenarioPacks.VOX_TEST_LABEL)
            pressSafe(go)
            finishClockStart(a)
        }

        var idleScreen: List<DistilledNode> = emptyList()

        suspend fun startTimerByIntent(tab: ClockTab): Boolean {
            if (!device.setTimer(pkg, TIMER_SECONDS, BuiltinScenarioPacks.VOX_TEST_LABEL)) return false
            settle(1_000L)
            awaitForeground()
            openClockTab(tab)
            val now = nodes()
            if (isRunning(now)) return true
            val go = clockStrategy.startControl(now) ?: return false
            pressSafe(go)
            return true
        }

        /** Picks a duration or preset on the timer page, then presses start. */
        suspend fun startTimerInUi(): Boolean {
            pickTimerDuration()
            val go = clockStrategy.startControl(nodes()) ?: return false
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

        suspend fun isRunning(screen: List<DistilledNode>): Boolean =
            clockStrategy.runState(screen) == RunState.RUNNING || isTicking(screen)

        /** Running evidence after a start: pause, new reset/stop controls, or a vanished start. */
        fun startedControls(screen: List<DistilledNode>): Boolean {
            if (clockStrategy.pauseControl(screen) != null) return true
            if (clockStrategy.resetControl(screen) != null && clockStrategy.resetControl(idleScreen) == null) return true
            val before = clockStrategy.startControl(idleScreen) ?: return false
            return V.label(before).isNotEmpty() && clockStrategy.startControl(screen) == null
        }

        suspend fun finishClockStart(a: ScenarioArtifact) {
            step("verify")
            var screen = waitFor(4) { startedControls(it) }
            var running = startedControls(screen)
            if (a.kind == ScenarioArtifactKind.STOPWATCH && readouts(screen).isNotEmpty()) {
                running = isTicking(screen)
                if (!running) {
                    screen = nodes()
                    running = isTicking(screen)
                }
            } else if (!running) {
                running = isTicking(screen)
            }
            if (running) {
                markVerified(a)
                verify(Check(true, "clock_running"))
            } else {
                // Keep the artifact so the batch cleanup still stops and resets it.
                val check = V.verifyRunning(nodes(), true)
                verifier = check.detail
                fail(check.detail)
            }
        }

        suspend fun clockStop(kind: ScenarioArtifactKind, tab: ClockTab) {
            artifact(kind)
            step("stop")
            openClockTab(tab)
            var current = nodes()
            val beforeReset = readouts(current)
            val pause = clockStrategy.pauseControl(current)
            if (pause != null) {
                pressSafe(pause)
            } else if (isTicking(current)) {
                current = nodes()
                clockStrategy.unlabeledToggle(current)?.let { pressSafe(it) }
            }
            step("reset")
            var resetPressed = false
            repeat(3) {
                val paused = nodes()
                val state = clockStrategy.runState(paused)
                if (state == RunState.IDLE) return@repeat
                val reset = clockStrategy.resetControl(paused) ?: V.cancelControlClock(paused)
                if (reset != null) {
                    pressSafe(reset)
                    resetPressed = true
                } else if (kind == ScenarioArtifactKind.TIMER && state != RunState.IDLE) {
                    val labelled = V.hasLabel(paused, BuiltinScenarioPacks.VOX_TEST_LABEL)
                    val delete = paused.filter { V.isDeleteControl(it) }.singleOrNull()
                    if (labelled && delete != null) {
                        press(delete, allowDelete = true)
                        confirmDeleteIfAsked()
                        resetPressed = true
                    }
                }
            }
            // Re-open the tab so a paused surface cannot look like the duration picker.
            openClockTab(tab)
            step("verify")
            val end = nodes()
            val ticking = isTicking(end)
            val state = clockStrategy.runState(end)
            val afterReset = readouts(end)
            // Unknown before-state is not evidence of an effect.
            val resetEffect = when {
                !resetPressed -> true
                V.isZeroReadout(end) -> true
                beforeReset.isNotEmpty() && afterReset != beforeReset -> true
                else -> false
            }
            // Positive stopwatch idle may override UNKNOWN; PAUSED never passes.
            val positiveIdle = kind == ScenarioArtifactKind.STOPWATCH &&
                V.isPositiveStopwatchIdle(end) && !ticking && resetEffect
            val pass = when {
                ticking || state == RunState.PAUSED -> false
                kind == ScenarioArtifactKind.STOPWATCH ->
                    positiveIdle || (state == RunState.IDLE && resetEffect && V.isPositiveStopwatchIdle(end))
                state == RunState.IDLE -> true
                else -> false
            }
            if (kind == ScenarioArtifactKind.STOPWATCH && pass && readouts(end).isNotEmpty() &&
                !V.isZeroReadout(end)
            ) {
                rememberDiag(end, state)
                verify(Check(false, "clock_not_zero"))
            }
            if (!pass) {
                leftoverCode = kind.wire
                BaseClockStrategy.logControlDiagnostics(
                    end,
                    if (kind == ScenarioArtifactKind.TIMER) "timer" else "stopwatch",
                )
                rememberDiag(end, state)
            }
            val detail = when {
                pass -> "clock_idle"
                state == RunState.PAUSED -> "clock_paused"
                kind == ScenarioArtifactKind.STOPWATCH && resetPressed && !resetEffect &&
                    !V.isZeroReadout(end) && state != RunState.UNKNOWN -> "clock_reset_ineffective"
                state == RunState.UNKNOWN -> "clock_unknown"
                else -> "clock_${state.name.lowercase()}"
            }
            verify(Check(pass, detail))
        }

        // ---- World clock ----

        suspend fun pickWorldCity(): String {
            val candidates = V.worldCityCandidates(ctx.localeIsRu)
            val present = mutableSetOf<String>()
            scanList { s ->
                candidates.filterTo(present) { V.cityMatches(s, it).isNotEmpty() }
                false
            }
            return candidates.firstOrNull { it !in present } ?: skip("artifact_already_exists")
        }

        suspend fun worldAdd() {
            step("open")
            openApp()
            step("tab")
            openClockTab(ClockTab.WORLD)
            step("add")
            val city = pickWorldCity()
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
            pressSafe(hit)

            step("verify")
            openClockTab(ClockTab.WORLD)
            var check = Check(false, "city_missing")
            scanList { s ->
                check = V.verifyCity(s, city, present = true)
                check.detail != "city_missing"
            }
            if (check.passed) {
                markVerified(track(ScenarioArtifactKind.WORLD_CITY, city))
                leftovers.put(pkg, ScenarioLeftoverKinds.WORLD_CITY, city, device.nowMs())
            }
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
                leftovers.remove(pkg, ScenarioLeftoverKinds.WORLD_CITY, a.label)
                verify(Check(true, "nothing_to_clean"))
                return
            }
            if (hits.size != 1) {
                // Recorded leftover must not be skipped away — fail so leftover=world_city sticks.
                if (ctx.isCleanup || leftovers.list(pkg, ScenarioLeftoverKinds.WORLD_CITY).contains(a.label)) {
                    leftoverCode = ScenarioArtifactKind.WORLD_CITY.wire
                    fail(if (hits.isEmpty()) "city_missing" else "city_ambiguous")
                }
                requireDeletable(a, hits.size)
            } else {
                requireDeletable(a, 1)
            }
            step("delete")
            removeCity(a.label, hits.single())
            step("verify")
            openClockTab(ClockTab.WORLD)
            val present = scanList { V.cityMatches(it, a.label).isNotEmpty() }
            if (!present) leftovers.remove(pkg, ScenarioLeftoverKinds.WORLD_CITY, a.label)
            if (present) leftoverCode = ScenarioArtifactKind.WORLD_CITY.wire
            verify(Check(!present, if (present) "city_still_present" else "city_removed"))
        }

        suspend fun removeCity(name: String, target: DistilledNode) {
            val aliases = V.cityAliases(name)
            val isCity = { n: DistilledNode ->
                val key = V.cardKey(n)
                aliases.any { key.contains(it) }
            }
            suspend fun unidentified(): Nothing {
                rememberDiag(nodes())
                // Cleanup must not soft-skip a recorded leftover — fail so the reason is kept.
                if (ctx.isCleanup || leftovers.list(pkg, ScenarioLeftoverKinds.WORLD_CITY).contains(name)) {
                    leftoverCode = ScenarioArtifactKind.WORLD_CITY.wire
                    fail("artifact_unidentified")
                }
                skip("artifact_unidentified")
            }
            checkStop()
            var selecting = device.longPress(target, pkg)
            if (selecting) {
                settle()
                val now = nodes()
                selecting = clockStrategy.inSelectionMode(now) ||
                    V.deleteControl(now) != null || V.selectionBoxes(now).isNotEmpty()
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
                val city = V.cityMatches(screen, name).singleOrNull() ?: run {
                    back()
                    unidentified()
                }
                val box = V.boxInRow(screen, city) ?: run {
                    back()
                    unidentified()
                }
                pressSafe(box)
                screen = nodes()
            }
            if (!clockStrategy.selectionIsArtifact(screen, isCity)) {
                leaveSelection()
                if (clockStrategy.selectionModeDelete) fail("selection_incorrect") else unidentified()
            }
            val delete = clockStrategy.selectionDelete(screen) ?: run {
                leaveSelection()
                fail("delete_control_missing")
            }
            press(delete, allowDelete = true)
            confirmDeleteIfAsked()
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

        /** Mini-player toggle label captured before playback was started. */
        var toggleBefore: String? = null

        fun isPlaying(screen: List<DistilledNode>): Boolean {
            if (strategy.pauseControl(screen) != null || sessionPlaying()) return true
            // VLC / players often hide chrome; check package windows for a pause control.
            val windowPause = media?.windowNodes(pkg)?.let { strategy.pauseControl(it) }
            if (windowPause != null) return true
            val before = toggleBefore ?: return false
            val now = strategy.miniPlayerToggle(screen)?.let(V::label) ?: return false
            return now.isNotEmpty() && now != before && !V.isPlayLabel(now)
        }

        /** True when this batch already owns media for [pkg] (artifact or sticky claim). */
        fun batchOwnsMedia(): Boolean =
            ctx.artifacts.get(pkg, ScenarioArtifactKind.MEDIA) != null ||
                ctx.batchOwnsMediaPackage(pkg)

        suspend fun pauseBatchOwnedMedia() {
            strategy.pauseControl(nodes())?.let { pressSafe(it) }
            media?.sessionsFor(pkg)?.firstOrNull { it.playing }?.let { media.pauseSession(it) }
            media?.pauseViaA11y(pkg)
            settle()
        }

        suspend fun refuseForeignPlayback() {
            if (!isPlaying(nodes())) return
            if (batchOwnsMedia()) {
                // Playback this batch started — pause and continue; never already_in_use.
                pauseBatchOwnedMedia()
                return
            }
            skip("already_in_use")
        }

        fun mediaFailReason(
            screen: List<DistilledNode>,
            attempted: Boolean,
            musicBefore: Boolean,
        ): String {
            if (attempted) strategy.playbackBlockerReason(screen)?.let { return it }
            if (!attempted) return "media_not_started"
            if (sessionPlaying()) return "playback_undetected"
            // Foreign music already active before start is not "our" undetected playback.
            if (!musicBefore && media?.isMusicActive() == true) return "playback_undetected"
            return "media_not_playing"
        }

        fun mediaListenerDiag(): String {
            val access = media?.hasMediaSessionAccess()
            val listener = when (access) {
                true -> "yes"
                false -> "no"
                null -> "unknown"
            }
            return "listener=$listener"
        }

        suspend fun media() {
            step("open")
            openApp()
            step("play")
            refuseForeignPlayback()
            // Align with notification_controls: Ya.Music often exposes pause/session late,
            // but AudioManager musicActive flips as soon as streaming starts.
            val musicBefore = media?.isMusicActive() == true
            val a = startMediaPlayback()
            ctx.claimMediaPackage(pkg)
            val playing = waitFor(12) {
                isPlaying(it) || (!musicBefore && media?.isMusicActive() == true) || sessionPlaying()
            }
            val uiPlaying = isPlaying(playing)
            val musicFlipped = !musicBefore && media?.isMusicActive() == true
            if (!uiPlaying && !musicFlipped && !sessionPlaying()) {
                logMediaStartDiagnostics(playing)
                lastDiag = "strategy=${strategy.name};${mediaListenerDiag()};" +
                    "music=${media?.isMusicActive() == true};" +
                    "sessions=${media?.sessionsFor(pkg)?.size ?: 0}"
                // Keep artifact so cleanup still pauses leftover playback.
                fail(mediaFailReason(playing, attempted = true, musicBefore = musicBefore))
            }
            markVerified(a)
            step("pause")
            val now = nodes()
            val pause = strategy.pauseControl(now)
                ?: strategy.miniPlayerToggle(now)?.takeIf { toggleBefore != null && isPlaying(now) }
            if (pause != null) {
                pressSafe(pause)
            } else {
                val session = media?.sessionsFor(pkg)?.firstOrNull { it.playing }
                if (session != null) {
                    if (media?.pauseSession(session) != true) fail("media_not_paused")
                    settle()
                } else if (musicFlipped && !uiPlaying) {
                    // Music is active but no in-app pause yet — try session pause after a short wait.
                    val late = waitFor(4) { isPlaying(it) || media?.sessionsFor(pkg)?.any { s -> s.playing } == true }
                    val lateSession = media?.sessionsFor(pkg)?.firstOrNull { it.playing }
                    val latePause = strategy.pauseControl(late)
                    when {
                        latePause != null -> pressSafe(latePause)
                        lateSession != null -> {
                            if (media?.pauseSession(lateSession) != true) fail("media_not_paused")
                            settle()
                        }
                        else -> unsupported("no_pause_control")
                    }
                } else {
                    unsupported("no_pause_control")
                }
            }
            var paused = waitFor(4) { !isPlaying(it) }
            if (isPlaying(paused)) {
                media?.sessionsFor(pkg)?.firstOrNull { it.playing }?.let {
                    media.pauseSession(it)
                    settle()
                    paused = nodes()
                }
            }
            if (isPlaying(paused)) fail("media_not_paused")
            toggleBefore = null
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

        /** Privacy-safe media start dump: control ids/classes only — never titles. */
        fun logMediaStartDiagnostics(screen: List<DistilledNode>) {
            val lines = screen.filter {
                it.clickable || V.viewId(it).contains("play") || V.viewId(it).contains("pause") ||
                    V.viewId(it).contains("vibe") || V.viewId(it).contains("wave")
            }.take(20).map { n ->
                "id=${n.viewId ?: "-"} cls=${n.cls ?: "-"} size=${V.width(n)}x${V.height(n)} top=${n.top}"
            }
            val sessions = media?.sessionsFor(pkg)?.size ?: 0
            val music = media?.isMusicActive() == true
            VoxDebugLog.w(
                TAG,
                "media start diagnostics strategy=${strategy.name} music=$music " +
                    "sessions=$sessions controls=${lines.joinToString("; ")}",
            )
        }

        /** Starts playback with the app's strategy; tracks the artifact before pressing. */
        suspend fun startMediaPlayback(): ScenarioArtifact {
            VoxDebugLog.i(TAG, "media start strategy=${strategy.name}")
            if (strategy.isVlc) return startVlc()
            if (strategy.isYandexMusic) return startYandexMusic()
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
            return playTarget(target ?: unsupported("no_play_control"))
        }

        suspend fun playTarget(first: DistilledNode): ScenarioArtifact {
            toggleBefore = strategy.miniPlayerToggle(nodes())?.let(V::label)?.takeIf { it.isNotEmpty() }
            val a = track(ScenarioArtifactKind.MEDIA, "media")
            ctx.claimMediaPackage(pkg)
            pressSafe(first)
            // An album, playlist or video page may need one more press.
            // VLC video often hides controls; wait longer and accept session/window evidence.
            val waits = if (strategy.isVlc) 5 else 3
            repeat(2) {
                val now = waitFor(waits) { isPlaying(it) || sessionPlaying() }
                if (isPlaying(now) || sessionPlaying()) return a
                val follow = strategy.playControl(now)
                    ?: strategy.playableItem(now)?.takeIf { V.label(it) != V.label(first) }
                    ?: return a
                pressSafe(follow)
            }
            return a
        }

        suspend fun startVlc(): ScenarioArtifact {
            var screen = nodes()
            var skips = 0
            while (strategy.isOnboarding(screen)) {
                val skip = strategy.skipOnboarding(screen)
                if (skip == null || skips++ >= 4) {
                    // Prefer skip/decline first; only then report a stuck permission wall.
                    unsupported(
                        if (strategy.isPermissionWall(screen)) "media_permission_blocked"
                        else "media_library_unread",
                    )
                }
                pressSafe(skip)
                screen = nodes()
            }
            val tab = strategy.findTab(screen, strategy.tabs)
            if (tab == null) {
                if (strategy.isPermissionWall(screen)) unsupported("media_permission_blocked")
                // No library navigation: only an explicit play control can start playback.
                return playTarget(strategy.playControl(screen) ?: unsupported("no_play_control"))
            }
            if (!V.isTabSelected(tab)) {
                pressSafe(tab)
                screen = waitFor(3) { s ->
                    strategy.playableItem(s) != null || strategy.isEmptyLibrary(s) ||
                        strategy.findTab(s, strategy.subTabs) != null
                }
            }
            val sub = strategy.findTab(screen, strategy.subTabs)
            if (sub != null && !V.isTabSelected(sub)) {
                pressSafe(sub)
                screen = waitFor(3) { s -> strategy.playableItem(s) != null || strategy.isEmptyLibrary(s) }
            }
            if (strategy.isEmptyLibrary(screen)) unsupported("no_local_media")
            val item = strategy.playableItem(screen) ?: strategy.playControl(screen)
            if (item == null) {
                unsupported(
                    when {
                        strategy.isPermissionWall(screen) -> "media_permission_blocked"
                        strategy.isEmptyLibrary(screen) -> "no_local_media"
                        else -> "media_library_unread"
                    },
                )
            }
            return playTarget(item)
        }

        suspend fun startYandexMusic(): ScenarioArtifact {
            var screen = nodes()
            // Try UI play first — never refuse on Plus/subscription banners before attempting.
            // Session play only when listener has a package-bound session (never unbound keys).
            fun home(s: List<DistilledNode>) =
                strategy.vibeControl(s) ?: strategy.playControl(s) ?: strategy.miniPlayerToggle(s)
                    ?.takeIf { V.isPlayLabel(V.label(it)) }
            home(screen)?.let { return playTarget(it) }
            // Package-bound session play only when a real session exists for this package.
            if (media?.hasMediaSessionAccess() == true) {
                media.sessionsFor(pkg).firstOrNull()?.let { session ->
                    val a = track(ScenarioArtifactKind.MEDIA, "media")
                    if (session.playing || media.playSession(session)) {
                        settle(800L)
                        if (isPlaying(nodes()) || sessionPlaying() || media.isMusicActive()) return a
                    }
                }
            }
            val main = strategy.findTab(screen, listOf("главная", "home"))
            if (main != null && !V.isTabSelected(main)) {
                pressSafe(main)
                screen = waitFor(4) { home(it) != null || strategy.playableItem(it) != null }
                if (isPlaying(screen)) return track(ScenarioArtifactKind.MEDIA, "media")
                home(screen)?.let { return playTarget(it) }
            }
            val collection = strategy.findTab(screen, listOf("коллекция", "collection"))
            if (collection != null) {
                pressSafe(collection)
                screen = waitFor(4) { strategy.playableItem(it) != null || strategy.playControl(it) != null }
                val liked = strategy.findTab(screen, listOf("мне нравится", "favorites", "liked tracks"))
                if (liked != null) {
                    pressSafe(liked)
                    screen = waitFor(4) { strategy.playableItem(it) != null }
                }
            }
            // Larger play / vibe targets: prefer explicit play ids and vibe over list rows.
            home(screen)?.let { return playTarget(it) }
            val target = strategy.playableItem(screen) ?: strategy.playControl(screen)
                ?: screen.firstOrNull { n ->
                    !V.isForbidden(n) && n.clickable && V.labels(n).any { V.isPlayLabel(it) } &&
                        !ClickOcclusionPolicy.isNavigationTab(n) &&
                        V.labels(n).none { l ->
                            val h = V.tabHead(l)
                            h.contains("plus") || h.contains("premium") || h.contains("подписк") ||
                                h.contains("войти") || h == "вход"
                        }
                }
            if (target == null) {
                if (media?.hasMediaSessionAccess() == true) {
                    media.sessionsFor(pkg).firstOrNull()?.let { session ->
                        val a = track(ScenarioArtifactKind.MEDIA, "media")
                        if (media.playSession(session)) {
                            settle(800L)
                            if (isPlaying(nodes()) || sessionPlaying() || media.isMusicActive()) return a
                        }
                    }
                }
                // Blocker only after a failed start, and only for a real actionable wall.
                val wall = strategy.playbackBlockerReason(screen)
                unsupported(wall ?: "no_play_control")
            }
            return playTarget(target)
        }

        suspend fun mediaCleanup() {
            artifact(ScenarioArtifactKind.MEDIA)
            step("pause")
            openApp()
            strategy.pauseControl(nodes())?.let { pressSafe(it) }
            media?.windowNodes(pkg)?.let { strategy.pauseControl(it) }?.let { n ->
                media.clickNode(n, pkg)
                settle()
            }
            media?.sessionsFor(pkg)?.firstOrNull { it.playing }?.let { media.pauseSession(it) }
            media?.pauseViaA11y(pkg)
            val screen = waitFor(4) { !isPlaying(it) }
            val still = isPlaying(screen) || sessionPlaying()
            if (still) leftoverCode = ScenarioArtifactKind.MEDIA.wire
            verify(Check(!still, if (still) "media_still_playing" else "media_paused"))
        }

        suspend fun mediaNotificationControls() {
            val bridge = media ?: unsupported("no_media_bridge")
            step("open")
            openApp()
            step("play")
            refuseForeignPlayback()
            val musicBefore = bridge.isMusicActive()
            val a = startMediaPlayback()
            ctx.claimMediaPackage(pkg)
            val playingUi = waitFor(12) {
                isPlaying(it) || (!musicBefore && bridge.isMusicActive()) || sessionPlaying()
            }
            if (!isPlaying(playingUi) && !sessionPlaying() && (musicBefore || !bridge.isMusicActive())) {
                logMediaStartDiagnostics(playingUi)
                lastDiag = "strategy=${strategy.name};${mediaListenerDiag()}"
                fail(mediaFailReason(playingUi, attempted = true, musicBefore = musicBefore))
            }
            markVerified(a)
            closeStep(ScenarioRunStatus.PASSED, null)

            // Optional lock-screen check: never lock; skip when unlocked.
            if (bridge.isDeviceLocked()) {
                VoxDebugLog.i(TAG, "lock_screen media check skipped (optional)")
            }

            val nc = MediaNotificationControlsRunner(bridge, mediaControlsStrategy)
                .run(pkg, titles = mediaTitles(playingUi))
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

        /** Title-like texts of the playing app, used to attribute a Control Center player. */
        fun mediaTitles(screen: List<DistilledNode>): List<String> {
            val pause = strategy.pauseControl(screen)
            return screen.filter { n ->
                val id = V.viewId(n)
                val text = n.text.orEmpty().trim()
                text.length >= 4 && !n.editable && n.id != pause?.id &&
                    (id.contains("title") || id.contains("track") || id.contains("song") ||
                        (pause != null && abs((n.top ?: 0) - (pause.top ?: 0)) < 400 && !n.clickable))
            }.mapNotNull { it.text?.trim() }.distinct().take(6)
        }

        fun shadeStatus(o: MediaNotificationControlsRunner.Outcome): ScenarioRunStatus = when (o) {
            MediaNotificationControlsRunner.Outcome.PASSED -> ScenarioRunStatus.PASSED
            MediaNotificationControlsRunner.Outcome.UNSUPPORTED -> ScenarioRunStatus.UNSUPPORTED
            MediaNotificationControlsRunner.Outcome.FAILED -> ScenarioRunStatus.FAILED
            MediaNotificationControlsRunner.Outcome.SKIPPED -> ScenarioRunStatus.SKIPPED
        }

        // ---- Vox tasks / notes ----

        suspend fun localItem(kind: ScenarioArtifactKind) {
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

        suspend fun requireLocal(store: LocalItems, a: ScenarioArtifact) {
            val current = a.localId?.let { store.get(it) }
            val matches =
                if (
                    current != null &&
                    current.first == a.label &&
                    current.second == a.createdAtMs
                ) {
                    1
                } else {
                    0
                }
            requireDeletable(a, matches)
        }
    }

    private interface LocalItems {
        suspend fun create(title: String): Pair<Long, Long>
        suspend fun get(id: Long): Pair<String, Long>?
        suspend fun rename(id: Long, title: String)
        suspend fun delete(id: Long)
    }

    private fun localStore(kind: ScenarioArtifactKind): LocalItems? = when (kind) {
        ScenarioArtifactKind.TASK -> tasks?.let { s ->
            object : LocalItems {
                override suspend fun create(title: String) =
                    s.createTask(title).let { it.id to it.createdAtMs }
                override suspend fun get(id: Long) =
                    s.getTask(id)?.let { it.title to it.createdAtMs }
                override suspend fun rename(id: Long, title: String) {
                    s.updateTask(id, TaskPatch(title = title))
                }
                override suspend fun delete(id: Long) {
                    s.deleteTask(id)
                }
            }
        }
        ScenarioArtifactKind.NOTE -> notes?.let { s ->
            object : LocalItems {
                override suspend fun create(title: String) =
                    s.createNote(title, title).let { it.id to it.createdAtMs }
                override suspend fun get(id: Long) =
                    s.getNote(id)?.let { it.title to it.createdAtMs }
                override suspend fun rename(id: Long, title: String) {
                    s.updateNote(id, NotePatch(title = title))
                }
                override suspend fun delete(id: Long) {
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
        private val READOUT = Regex("""\d{1,2}[:.,]\d{2}|\d+\s*(сек|sec|мин|min)""")
        private const val GMAIL = "com.google.android.gm"
        private const val PAGE_POLLS = 20
        private val SHADE_STEPS = listOf(
            "shade",
            "pause",
            "play_notif",
            "pause_again",
            "dismiss",
        )
        private const val MAX_STALE_ALARMS = 4
        private val AGENT_FALLBACK_IDS = setOf(
            "calendar.open_today",
            "weather.read_temperature",
            "health.open_read",
            "blood_glucose.open_read",
        )
    }
}
