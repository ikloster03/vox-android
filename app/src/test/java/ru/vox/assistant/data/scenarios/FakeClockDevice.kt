package ru.vox.assistant.data.scenarios

import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

/** Stateful HyperOS-like Clock fixture for builtin scenario tests. */
class FakeClockDevice(val pkg: String = "com.android.deskclock") : ScenarioDevice {

    data class Alarm(var minutes: Int, val label: String, var on: Boolean)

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
    var cityPicker = false
    var cityQuery = ""
    var selectedCity: String? = null
    var confirmDelete = false
    var hideEditorLabel = false
    val pressed = mutableListOf<String>()

    private fun subtitle(a: Alarm) = if (a.label.isEmpty()) "Однократно" else "Однократно | ${a.label}"

    override suspend fun launch(packageName: String): Boolean {
        foreground = packageName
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
            confirmDelete -> {
                add(text = "Удалить будильник?")
                add(text = "Удалить", clickable = true, t = 400)
                add(text = "Отмена", clickable = true, t = 500)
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
                        add(desc = if (state == "running") "Пауза" else "Старт", clickable = true, t = 2000)
                        if (state == "paused") add(desc = "Сброс", clickable = true, t = 2100)
                    }
                }
                tabs.forEachIndexed { i, name ->
                    add(text = name, clickable = true, selected = name == tab, l = i * 300, t = 2500, r = i * 300 + 300)
                }
            }
        }
        return out
    }

    override suspend fun click(node: DistilledNode, packageName: String, selfOnly: Boolean): Boolean {
        val label = node.text ?: node.desc.orEmpty()
        pressed += label
        val e = editor
        when {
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
                cities += label
                cityPicker = false
                cityQuery = ""
            }
            selectedCity != null && label == "Удалить" -> {
                cities.remove(selectedCity)
                selectedCity = null
            }
            label in tabs -> tab = label
            node.cls == "SlidingButton" -> alarms.first { node.row == row(it) }.let { it.on = !it.on }
            tab == "Будильник" -> {
                val index = ((node.top ?: 300) - 300) / 280
                editor = alarms[index]
                editorMinute = alarms[index].minutes % 60
            }
            label == "Добавить" -> cityPicker = true
            tab == "Таймер" -> timer = next(label)
            tab == "Секундомер" -> stopwatch = next(label)
        }
        return true
    }

    private fun row(a: Alarm) = "${ScenarioScreenVerifiers.formatTime(a.minutes)}, ${subtitle(a)}"

    private fun next(label: String) = when (label) {
        "Старт" -> "running"
        "Пауза" -> "paused"
        else -> "idle"
    }

    override suspend fun longClick(node: DistilledNode, packageName: String): Boolean {
        if (tab != "Мировые часы") return false
        selectedCity = node.text
        return true
    }

    override suspend fun setText(node: DistilledNode, packageName: String, text: String): Boolean {
        cityQuery = text
        return true
    }

    override suspend fun stepPicker(node: DistilledNode, packageName: String, forward: Boolean): Boolean {
        editorMinute += if (forward) 1 else -1
        return true
    }

    override suspend fun scroll(packageName: String, down: Boolean) = false

    override suspend fun back(): Boolean {
        when {
            confirmDelete -> confirmDelete = false
            editor != null -> editor = null
            cityPicker -> cityPicker = false
            selectedCity != null -> selectedCity = null
            else -> foreground = "launcher"
        }
        return true
    }

    override suspend fun settle(ms: Long, ticking: Boolean) = Unit

    override suspend fun setAlarm(packageName: String, hour: Int, minute: Int, label: String): Boolean {
        alarms += Alarm(hour * 60 + minute, label, true)
        return true
    }

    override suspend fun setTimer(packageName: String, seconds: Int, label: String): Boolean {
        timer = "running"
        return true
    }

    override suspend fun openUrl(packageName: String, url: String) = false
    override fun nowMs() = 1_000L
    override fun localMinutes() = 10 * 60
}
