package ru.vox.assistant.data.scenarios

import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

/** Stateful HyperOS-like Clock fixture for builtin scenario tests. */
class FakeClockDevice(val pkg: String = "com.android.deskclock") : ScenarioDevice {

    data class Alarm(var minutes: Int, var label: String, var on: Boolean)

    val alarms = mutableListOf(
        Alarm(7 * 60, "Работа", true),
        Alarm(8 * 60, "", false),
    )
    val cities = mutableListOf("Лондон")
    var tabs = listOf("Будильник", "Мировые часы", "Секундомер", "Таймер")
    var tab = "Будильник"
    var foreground: String? = "ru.vox.assistant"
    var timer = "idle"
    var stopwatch = "idle"
    var editor: Alarm? = null
    var editorMinute = 0
    var rejectCityClick = false
    var cityPicker = false
    var cityQuery = ""
    var selectedCity: String? = null
    /** HyperOS alarm selection mode (label of selected Vox alarm). */
    var selectedAlarmLabel: String? = null
    var selectedAlarmMinutes: Int? = null
    var confirmDelete = false
    var confirmSelectionDelete = false
    var hideEditorLabel = false
    val pressed = mutableListOf<String>()
    var newAlarm = false
    var editorHour = 0
    var timerMinutes = 0
    /** When true, ACTION_CLICK on tabs fails and only a tap works. */
    var tabsNeedTap = false
    /** Timer running without a «Пауза» contentDescription (round control only). */
    var timerUnlabeledRunning = false
    /** Stopwatch uses an unlabeled round start button. */
    var stopwatchRoundStart = false
    var timerTick = 0
    /** Forces selection mode to highlight a non-Vox row after long-press. */
    var corruptSelection = false
    var intents = 0
    /** ACTION_LONG_CLICK reports success without entering selection mode. */
    var longClickIgnored = false
    var gestures = 0
    /** Timer keeps running but shows no evidence of it. */
    var timerHidden = false
    /** When true, paused timer/stopwatch shows «Отменить» instead of «Сброс». */
    var cancelUsesOtmenit = false
    /** Intent create leaves the label blank (HyperOS ignoring EXTRA_MESSAGE). */
    var intentDropsLabel = false
    /** Selection delete throws away the delete control (forces disable fallback). */
    var blockSelectionDelete = false
    var duplicateOnDelete = false
    /** First opens land in selection mode (leftover from prior cleanup). */
    var openInSelection = false
    /** Reads before this many settle calls omit the tab strip (pre-layout). */
    var tabsHiddenUntilSettles = 0
    var settleCount = 0
    /** After stop, stopwatch keeps a lone reset control (UNKNOWN). */
    var stopwatchUnknownAfterStop = false

    private fun subtitle(a: Alarm) = if (a.label.isEmpty()) "Однократно" else "Однократно | ${a.label}"

    override suspend fun launch(packageName: String): Boolean {
        foreground = packageName
        if (packageName == pkg && openInSelection && selectedAlarmLabel == null) {
            selectedAlarmLabel = alarms.firstOrNull()?.label ?: "Работа"
            selectedAlarmMinutes = alarms.firstOrNull()?.minutes
            openInSelection = false
        }
        return true
    }

    override suspend fun read(): ScenarioScreen =
        if (foreground == pkg) ScenarioScreen(pkg, nodes()) else ScenarioScreen(foreground, emptyList())

    fun nodes(): List<DistilledNode> {
        val out = mutableListOf<DistilledNode>()
        fun add(
            text: String? = null,
            desc: String? = null,
            cls: String? = null,
            viewId: String? = null,
            clickable: Boolean = false,
            editable: Boolean = false,
            checked: Boolean? = null,
            selected: Boolean? = null,
            row: String? = null,
            l: Int = 40,
            t: Int = 200,
            r: Int = 900,
            b: Int = t + 80,
        ) {
            out += DistilledNode(
                id = out.size + 1, text = text, desc = desc, cls = cls, viewId = viewId,
                clickable = clickable, editable = editable, checked = checked, selected = selected,
                packageName = pkg, left = l, top = t, right = r, bottom = b, row = row,
            )
        }
        val e = editor
        when {
            confirmDelete || confirmSelectionDelete -> {
                add(text = if (confirmSelectionDelete) "Удалить?" else "Удалить будильник?")
                add(text = "Удалить", clickable = true, t = 400)
                add(text = "Отмена", clickable = true, t = 500)
            }
            selectedAlarmLabel != null -> {
                add(text = "Выбран 1 объект", t = 100)
                alarms.forEachIndexed { i, a ->
                    val top = 300 + i * 280
                    val time = ScenarioScreenVerifiers.formatTime(a.minutes)
                    val row = "$time, ${subtitle(a)}"
                    add(text = time, t = top, r = 280, row = row)
                    add(text = subtitle(a), t = top + 100, row = row)
                    val checked = a.label == selectedAlarmLabel &&
                        (selectedAlarmMinutes == null || a.minutes == selectedAlarmMinutes)
                    add(cls = "CheckBox", checked = checked, row = row, l = 950, t = top, r = 1050)
                }
                add(text = "Удалить", clickable = true, t = 2400)
                add(desc = "✕", clickable = true, t = 100, l = 1000, r = 1100)
            }
            e != null && newAlarm -> {
                add(text = "Новый будильник", t = 100)
                add(text = editorHour.toString(), cls = "NumberPicker", viewId = "hour", t = 300, r = 400)
                add(text = editorMinute.toString(), cls = "NumberPicker", viewId = "minute", l = 500, t = 300)
                add(text = e.label.ifEmpty { "Описание" }, viewId = "label", editable = true, t = 600)
                add(desc = "Готово", clickable = true, t = 100, l = 1000, r = 1100)
                add(desc = "Отмена", clickable = true, t = 100)
            }
            e != null -> {
                add(text = "Редактировать будильник", t = 100)
                add(text = (e.minutes / 60).toString(), cls = "NumberPicker", viewId = "hour", t = 300, r = 400)
                add(text = editorMinute.toString(), cls = "NumberPicker", viewId = "minute", l = 500, t = 300)
                if (!hideEditorLabel) add(text = e.label, t = 600)
                add(desc = "Готово", clickable = true, t = 100, l = 1000, r = 1100)
                add(desc = "Отмена", clickable = true, t = 100)
                add(text = "Удалить", clickable = true, t = 900)
            }
            cityPicker -> {
                add(text = cityQuery, viewId = "search_src_text", editable = true, t = 100)
                if (cityQuery.isNotEmpty()) add(text = cityQuery, clickable = true, t = 300)
            }
            selectedCity != null -> {
                add(text = "Выбрано: 1", t = 100)
                cities.forEachIndexed { i, c ->
                    val top = 300 + i * 200
                    add(text = c, t = top)
                    add(cls = "CheckBox", checked = c == selectedCity, row = c, l = 950, t = top, r = 1050)
                }
                add(text = "Удалить", clickable = true, t = 2400)
            }
            else -> {
                out += DistilledNode(
                    id = 1000, cls = "OriginalViewPager", viewId = "viewpager", scrollable = true,
                    packageName = pkg, left = 0, top = 0, right = 1200, bottom = 2600,
                )
                when (tab) {
                    "Будильник" -> alarms.forEachIndexed { i, a ->
                        val top = 300 + i * 280
                        val time = ScenarioScreenVerifiers.formatTime(a.minutes)
                        add(text = time, t = top, r = 280)
                        add(text = subtitle(a), t = top + 100)
                        add(
                            text = if (a.on) "Включено" else "Отключено", desc = "Будильник",
                            cls = "SlidingButton", clickable = true, checked = a.on,
                            row = "$time, ${subtitle(a)}", l = 980, t = top + 40, r = 1130,
                        )
                    }
                    "Мировые часы" -> {
                        cities.forEachIndexed { i, c -> add(text = c, clickable = true, t = 300 + i * 200) }
                        add(desc = "Добавить", cls = "FloatingActionButton", clickable = true, l = 1000, t = 2000, r = 1150)
                    }
                    "Таймер", "Секундомер" -> {
                        val state = if (tab == "Таймер") timer else stopwatch
                        if (tab == "Таймер" && state == "idle") {
                            add(text = "0", cls = "NumberPicker", viewId = "hour", t = 500, r = 300)
                            add(text = timerMinutes.toString(), cls = "NumberPicker", viewId = "minute", l = 400, t = 500, r = 700)
                            add(text = "0", cls = "NumberPicker", viewId = "second", l = 800, t = 500, r = 1100)
                        }
                        if (tab == "Секундомер" && stopwatchUnknownAfterStop && state == "idle") {
                            // Orphan reset + non-zero readout → UNKNOWN (must never pass).
                            add(text = "00:12.34", t = 400, r = 400)
                            add(desc = "Сброс", clickable = true, t = 2100)
                        } else if (tab == "Таймер" && state == "running" && timerHidden) {
                            add(desc = "Старт", clickable = true, t = 2000)
                        } else if (tab == "Таймер" && state == "running" && timerUnlabeledRunning) {
                            val tick = "5:%02d".format(59 - (timerTick % 60))
                            add(text = tick, t = 400, r = 400)
                            add(
                                cls = "ImageButton", viewId = "center_button", clickable = true,
                                l = 500, t = 1900, r = 700, b = 2100,
                            )
                            add(desc = "Сброс", clickable = true, t = 2100)
                        } else if (tab == "Секундомер" && stopwatchRoundStart && state != "paused") {
                            val secs = if (state == "idle") 0 else timerTick % 60
                            add(text = "00:%02d.00".format(secs), t = 400, r = 400)
                            add(cls = "ImageView", clickable = true, l = 500, t = 1900, r = 700, b = 2100)
                        } else if (tab == "Секундомер" && state == "idle" && !stopwatchUnknownAfterStop) {
                            add(text = "00:00.00", t = 400, r = 400)
                            add(desc = "Старт", clickable = true, t = 2000)
                        } else if (!(tab == "Секундомер" && stopwatchUnknownAfterStop && state == "idle")) {
                            add(desc = if (state == "running") "Пауза" else "Старт", clickable = true, t = 2000)
                        }
                        if (state == "paused") {
                            // HyperOS paused timer uses «Отменить», not always «Сброс».
                            add(desc = if (cancelUsesOtmenit) "Отменить" else "Сброс", clickable = true, t = 2100)
                        }
                    }
                }
                if (tab == "Будильник") {
                    add(desc = "+", cls = "FloatingActionButton", clickable = true, l = 1000, t = 2000, r = 1150)
                }
                if (settleCount >= tabsHiddenUntilSettles) {
                    tabs.forEachIndexed { i, name ->
                        add(text = name, clickable = true, selected = name == tab, l = i * 300, t = 2500, r = i * 300 + 300)
                    }
                }
            }
        }
        return out
    }

    override suspend fun click(node: DistilledNode, packageName: String, selfOnly: Boolean): Boolean {
        val label = node.text ?: node.desc.orEmpty()
        if (tabsNeedTap && label in tabs) return false
        pressed += label
        val e = editor
        when {
            e != null && newAlarm -> when (label) {
                "Готово" -> {
                    e.minutes = editorHour * 60 + editorMinute
                    alarms += e
                    editor = null
                    newAlarm = false
                }
                "Отмена" -> {
                    editor = null
                    newAlarm = false
                }
            }
            label == "+" -> {
                editor = Alarm(0, "", true)
                editorHour = 7
                editorMinute = 0
                newAlarm = true
            }
            confirmDelete && label == "Удалить" -> {
                alarms.remove(e)
                editor = null
                confirmDelete = false
            }
            e != null -> when (label) {
                "Готово" -> {
                    e.minutes = e.minutes / 60 * 60 + editorMinute
                    editor = null
                }
                "Отмена" -> editor = null
                "Удалить" -> confirmDelete = true
            }
            cityPicker -> {
                if (rejectCityClick) return false
                cities += label
                cityPicker = false
                cityQuery = ""
            }
            selectedCity != null && label == "Удалить" -> {
                cities.remove(selectedCity)
                selectedCity = null
            }
            confirmSelectionDelete && label == "Удалить" -> {
                val minutes = selectedAlarmMinutes
                alarms.removeAll {
                    it.label == selectedAlarmLabel && (minutes == null || it.minutes == minutes)
                }
                selectedAlarmLabel = null
                selectedAlarmMinutes = null
                confirmSelectionDelete = false
            }
            selectedAlarmLabel != null && (label == "Удалить" || label == "✕") -> {
                if (label == "Удалить") {
                    if (duplicateOnDelete) {
                        alarms += alarms.single { it.label == selectedAlarmLabel }.copy()
                        duplicateOnDelete = false
                    }
                    if (blockSelectionDelete) return false
                    confirmSelectionDelete = true
                } else {
                    selectedAlarmLabel = null
                }
            }
            label in tabs -> tab = label
            node.cls == "SlidingButton" -> alarms.first { node.row == row(it) }.let { it.on = !it.on }
            tab == "Будильник" -> {
                val index = ((node.top ?: 300) - 300) / 280
                editor = alarms[index]
                editorMinute = alarms[index].minutes % 60
            }
            label == "Добавить" -> cityPicker = true
            tab == "Таймер" -> {
                if (timerUnlabeledRunning && node.viewId == "center_button" && timer == "running") {
                    timer = "paused"
                } else if (timerHidden && timer == "running") {
                    timer = "paused"
                } else {
                    timer = if (label == "Старт" && timerMinutes == 0) "idle" else next(label)
                }
                if (timer == "running") timerTick++
            }
            tab == "Секундомер" -> {
                if (stopwatchRoundStart && node.cls == "ImageView") {
                    stopwatch = if (stopwatch == "running") "paused" else "running"
                } else {
                    stopwatch = next(label)
                }
            }
        }
        return true
    }

    private fun row(a: Alarm) = "${ScenarioScreenVerifiers.formatTime(a.minutes)}, ${subtitle(a)}"

    private fun next(label: String) = when (label) {
        "Старт" -> "running"
        "Пауза" -> "paused"
        "Сброс", "Отменить" -> {
            timerTick = 0
            "idle"
        }
        else -> "idle"
    }

    override suspend fun longPressGesture(node: DistilledNode, packageName: String): Boolean {
        gestures++
        val was = longClickIgnored
        longClickIgnored = false
        return longClick(node, packageName).also { longClickIgnored = was }
    }

    override suspend fun longClick(node: DistilledNode, packageName: String): Boolean {
        if (longClickIgnored) return true
        when (tab) {
            "Мировые часы" -> {
                selectedCity = node.text
                return true
            }
            "Будильник" -> {
                val index = ((node.top ?: 300) - 300) / 280
                if (index in alarms.indices) {
                    val picked = if (corruptSelection) alarms.first { it.label == "Работа" } else alarms[index]
                    selectedAlarmLabel = picked.label
                    selectedAlarmMinutes = picked.minutes
                    return true
                }
            }
        }
        return false
    }

    override suspend fun tap(node: DistilledNode, packageName: String): Boolean {
        val was = tabsNeedTap
        tabsNeedTap = false
        return click(node, packageName, false).also { tabsNeedTap = was }
    }

    override suspend fun setText(node: DistilledNode, packageName: String, text: String): Boolean {
        if (newAlarm) {
            editor?.label = text
            return true
        }
        cityQuery = text
        return true
    }

    override suspend fun stepPicker(node: DistilledNode, packageName: String, forward: Boolean): Boolean {
        val d = if (forward) 1 else -1
        when {
            editor == null && tab == "Таймер" -> timerMinutes += d
            node.viewId == "hour" -> editorHour = (editorHour + d + 24) % 24
            else -> editorMinute = (editorMinute + d + 60) % 60
        }
        return true
    }

    override suspend fun scroll(packageName: String, down: Boolean) = false

    override suspend fun back(): Boolean {
        when {
            confirmDelete -> confirmDelete = false
            confirmSelectionDelete -> confirmSelectionDelete = false
            editor != null -> {
                editor = null
                newAlarm = false
            }
            cityPicker -> cityPicker = false
            selectedCity != null -> selectedCity = null
            selectedAlarmLabel != null -> {
                selectedAlarmLabel = null
                selectedAlarmMinutes = null
            }
            else -> foreground = "launcher"
        }
        return true
    }

    override suspend fun settle(ms: Long, ticking: Boolean) {
        settleCount++
        if (timer == "running" || stopwatch == "running") timerTick++
    }

    override suspend fun setAlarm(packageName: String, hour: Int, minute: Int, label: String): Boolean {
        intents++
        alarms += Alarm(hour * 60 + minute, if (intentDropsLabel) "" else label, true)
        return true
    }

    override suspend fun setTimer(packageName: String, seconds: Int, label: String): Boolean {
        intents++
        timer = "running"
        timerTick = 0
        return true
    }

    override suspend fun openUrl(packageName: String, url: String) = false
    override fun nowMs() = 1_000L
    override fun localMinutes() = 10 * 60
}
