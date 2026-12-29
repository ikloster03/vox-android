package ru.vox.assistant.data.scenarios

import ru.vox.core.data.scenarios.ScenarioType

/**
 * Versioned builtin Explorer scenario packs (RU/EN). Safe non-sending only.
 * Each builtin id maps to a deterministic routine in [BuiltinScenarioExecutor].
 */
object BuiltinScenarioPacks {
    const val BUILTIN_PACK_VERSION = 3
    const val VOX_TEST_LABEL = "Vox тест"
    const val WORLD_CITY = "Токио"
    const val WORLD_CITY_EN = "Tokyo"
    const val ALARM_OFFSET_MINUTES = 30
    const val ALARM_EDIT_SHIFT_MINUTES = 5

    private val cache: List<ScenarioDefinition> by lazy {
        clocks() + communication() + planning() + media() + healthUtils()
    }

    fun all(): List<ScenarioDefinition> = cache

    fun byId(id: String): ScenarioDefinition? = cache.firstOrNull { it.id == id }

    fun clocks(): List<ScenarioDefinition> = listOf(
        def(
            id = "clocks.alarm.create",
            categoryId = "clocks",
            titleRu = "Создать будильник «Vox тест»",
            titleEn = "Create «Vox тест» alarm",
            prompt = "Создаёт разовый будильник через $ALARM_OFFSET_MINUTES минут с меткой " +
                "«$VOX_TEST_LABEL» и проверяет его в списке. Другие будильники не трогает.",
            promptEn = "Creates a one-off alarm $ALARM_OFFSET_MINUTES minutes from now labelled " +
                "«$VOX_TEST_LABEL» and verifies it in the list. Other alarms are left alone.",
            steps = listOf(
                OPEN,
                step("precheck", "Проверить, что тестового будильника нет", "Check no test alarm exists"),
                step("create", "Создать будильник", "Create alarm", "set_alarm label=$VOX_TEST_LABEL"),
                step("verify", "Проверить в списке", "Verify in list", "AlarmGoalVerifier"),
            ),
            verifierId = "alarm_goal",
            mutating = true,
            artifact = ScenarioArtifactKind.ALARM,
            cleanupScenarioId = "clocks.alarm.delete",
            createsArtifactLabel = VOX_TEST_LABEL,
        ),
        def(
            id = "clocks.alarm.edit",
            categoryId = "clocks",
            titleRu = "Изменить время «Vox тест»",
            titleEn = "Edit «Vox тест» alarm time",
            prompt = "Сдвигает время тестового будильника «$VOX_TEST_LABEL» на " +
                "$ALARM_EDIT_SHIFT_MINUTES минут и проверяет новое время.",
            promptEn = "Moves the «$VOX_TEST_LABEL» test alarm by $ALARM_EDIT_SHIFT_MINUTES " +
                "minutes and verifies the new time.",
            steps = listOf(
                FIND_ALARM,
                step("edit", "Изменить время", "Change time"),
                step("verify", "Проверить новое время", "Verify new time", "AlarmGoalVerifier"),
            ),
            verifierId = "alarm_goal",
            mutating = true,
            artifact = ScenarioArtifactKind.ALARM,
            requiresScenarioId = "clocks.alarm.create",
        ),
        def(
            id = "clocks.alarm.disable",
            categoryId = "clocks",
            titleRu = "Выключить «Vox тест»",
            titleEn = "Disable «Vox тест» alarm",
            prompt = "Выключает тестовый будильник «$VOX_TEST_LABEL» через set_toggle и " +
                "проверяет состояние.",
            promptEn = "Turns the «$VOX_TEST_LABEL» test alarm off with set_toggle and " +
                "verifies its state.",
            steps = listOf(
                FIND_ALARM,
                step("toggle", "Выключить переключатель", "Turn switch off", "set_toggle false"),
                step("verify", "Проверить состояние", "Verify state", "AlarmGoalVerifier"),
            ),
            verifierId = "alarm_goal",
            mutating = true,
            artifact = ScenarioArtifactKind.ALARM,
            requiresScenarioId = "clocks.alarm.create",
        ),
        def(
            id = "clocks.alarm.enable",
            categoryId = "clocks",
            titleRu = "Включить «Vox тест»",
            titleEn = "Enable «Vox тест» alarm",
            prompt = "Включает тестовый будильник «$VOX_TEST_LABEL» через set_toggle и " +
                "проверяет состояние.",
            promptEn = "Turns the «$VOX_TEST_LABEL» test alarm on with set_toggle and " +
                "verifies its state.",
            steps = listOf(
                FIND_ALARM,
                step("toggle", "Включить переключатель", "Turn switch on", "set_toggle true"),
                step("verify", "Проверить состояние", "Verify state", "AlarmGoalVerifier"),
            ),
            verifierId = "alarm_goal",
            mutating = true,
            artifact = ScenarioArtifactKind.ALARM,
            requiresScenarioId = "clocks.alarm.create",
        ),
        def(
            id = "clocks.alarm.delete",
            categoryId = "clocks",
            titleRu = "Удалить «Vox тест»",
            titleEn = "Delete «Vox тест» alarm",
            prompt = "Удаляет только будильник «$VOX_TEST_LABEL», созданный этим запуском. " +
                "Если его нельзя однозначно найти, удаление пропускается.",
            promptEn = "Deletes only the «$VOX_TEST_LABEL» alarm created by this run. " +
                "If it cannot be identified uniquely, the delete is skipped.",
            steps = listOf(
                FIND_ALARM,
                step("delete", "Удалить тестовый будильник", "Delete test alarm"),
                step("verify", "Проверить, что будильник удалён", "Verify alarm is gone", "AlarmGoalVerifier"),
            ),
            verifierId = "alarm_goal",
            mutating = true,
            artifact = ScenarioArtifactKind.ALARM,
            requiresScenarioId = "clocks.alarm.create",
            deletesArtifactLabel = VOX_TEST_LABEL,
        ),
        def(
            id = "clocks.timer.start",
            categoryId = "clocks",
            titleRu = "Запустить таймер",
            titleEn = "Start timer",
            prompt = "Открывает таймер и запускает его. Если таймер уже идёт, сценарий пропускается.",
            promptEn = "Opens the timer and starts it. Skipped if a timer is already running.",
            steps = listOf(
                OPEN,
                step("tab", "Открыть таймер", "Open timer"),
                step("start", "Запустить таймер", "Start timer"),
                step("verify", "Проверить, что таймер идёт", "Verify timer is running"),
            ),
            verifierId = "clock_running",
            mutating = true,
            artifact = ScenarioArtifactKind.TIMER,
            cleanupScenarioId = "clocks.timer.stop",
        ),
        def(
            id = "clocks.timer.stop",
            categoryId = "clocks",
            titleRu = "Остановить таймер",
            titleEn = "Stop timer",
            prompt = "Останавливает и сбрасывает таймер, запущенный этим сценарием.",
            promptEn = "Stops and resets the timer started by this run.",
            steps = listOf(
                step("stop", "Остановить таймер", "Stop timer"),
                step("reset", "Сбросить таймер", "Reset timer"),
                step("verify", "Проверить, что таймер остановлен", "Verify timer is stopped"),
            ),
            verifierId = "clock_running",
            mutating = true,
            artifact = ScenarioArtifactKind.TIMER,
            requiresScenarioId = "clocks.timer.start",
        ),
        def(
            id = "clocks.stopwatch.start",
            categoryId = "clocks",
            titleRu = "Запустить секундомер",
            titleEn = "Start stopwatch",
            prompt = "Открывает секундомер и запускает его. Если секундомер уже идёт, сценарий пропускается.",
            promptEn = "Opens the stopwatch and starts it. Skipped if it is already running.",
            steps = listOf(
                OPEN,
                step("tab", "Открыть секундомер", "Open stopwatch"),
                step("start", "Запустить секундомер", "Start stopwatch"),
                step("verify", "Проверить, что секундомер идёт", "Verify stopwatch is running"),
            ),
            verifierId = "clock_running",
            mutating = true,
            artifact = ScenarioArtifactKind.STOPWATCH,
            cleanupScenarioId = "clocks.stopwatch.stop",
            recipeQueryRu = "Запусти секундомер",
            recipeQueryEn = "Start the stopwatch",
        ),
        def(
            id = "clocks.stopwatch.stop",
            categoryId = "clocks",
            titleRu = "Остановить секундомер",
            titleEn = "Stop stopwatch",
            prompt = "Останавливает и сбрасывает секундомер, запущенный этим сценарием.",
            promptEn = "Stops and resets the stopwatch started by this run.",
            steps = listOf(
                step("stop", "Остановить секундомер", "Stop stopwatch"),
                step("reset", "Сбросить секундомер", "Reset stopwatch"),
                step("verify", "Проверить, что секундомер остановлен", "Verify stopwatch is stopped"),
            ),
            verifierId = "clock_running",
            mutating = true,
            artifact = ScenarioArtifactKind.STOPWATCH,
            requiresScenarioId = "clocks.stopwatch.start",
        ),
        def(
            id = "clocks.worldclock.add_city",
            categoryId = "clocks",
            titleRu = "Добавить город в мировые часы",
            titleEn = "Add a world clock city",
            prompt = "Добавляет город «$WORLD_CITY» в мировые часы, проверяет его и затем " +
                "удаляет этот же город. Если мировых часов нет, сценарий помечается как неподдерживаемый.",
            promptEn = "Adds «$WORLD_CITY_EN» to the world clock, verifies it, and then removes " +
                "that same city. Reported as unsupported when there is no world clock.",
            steps = listOf(
                OPEN,
                step("tab", "Открыть мировые часы", "Open world clock"),
                step("add", "Добавить город", "Add city"),
                step("verify", "Проверить город в списке", "Verify city in list"),
            ),
            verifierId = "world_city",
            mutating = true,
            artifact = ScenarioArtifactKind.WORLD_CITY,
            cleanupScenarioId = "clocks.worldclock.remove_city",
            createsArtifactLabel = WORLD_CITY,
        ),
        def(
            id = "clocks.worldclock.remove_city",
            categoryId = "clocks",
            titleRu = "Удалить тестовый город",
            titleEn = "Remove test city",
            prompt = "Удаляет только город, добавленный этим запуском.",
            promptEn = "Removes only the city added by this run.",
            steps = listOf(
                step("find", "Найти город", "Find city"),
                step("delete", "Удалить город", "Remove city"),
                step("verify", "Проверить, что город удалён", "Verify city is gone"),
            ),
            verifierId = "world_city",
            mutating = true,
            artifact = ScenarioArtifactKind.WORLD_CITY,
            requiresScenarioId = "clocks.worldclock.add_city",
            deletesArtifactLabel = WORLD_CITY,
            cleanupOnly = true,
        ),
    )

    private fun communication(): List<ScenarioDefinition> = listOf(
        nosendCompose("messenger", "мессенджер", "messenger"),
        nosendCompose("sms", "SMS", "SMS"),
        nosendCompose("mail", "почту", "mail"),
        def(
            id = "calls.open_search_nocall",
            categoryId = "calls_contacts",
            titleRu = "Поиск контакта без звонка",
            titleEn = "Search contact without calling",
            prompt = "Открывает контакты, ищет тестовый запрос и возвращается назад. Звонок не выполняется.",
            promptEn = "Opens contacts, searches a test query and goes back. No call is placed.",
            steps = listOf(OPEN, SEARCH, BACK),
            verifierId = "search_field",
        ),
        def(
            id = "browser.open_and_read_title",
            categoryId = "browser",
            titleRu = "Открыть URL и прочитать заголовок",
            titleEn = "Open URL and read title",
            prompt = "Открывает example.com в браузере и проверяет заголовок страницы.",
            promptEn = "Opens example.com in the browser and checks the page title.",
            steps = listOf(
                step("open_url", "Открыть адрес", "Open URL"),
                step("verify", "Прочитать заголовок", "Read title"),
            ),
            verifierId = "page_title",
        ),
    )

    private fun planning(): List<ScenarioDefinition> = listOf(
        def(
            id = "calendar.open_today",
            categoryId = "calendar",
            titleRu = "Открыть сегодняшний день",
            titleEn = "Open today's calendar view",
            prompt = "Открывает календарь и переходит к сегодняшнему дню. События не меняются.",
            promptEn = "Opens the calendar and goes to today. Events are not changed.",
            steps = listOf(
                OPEN,
                step("today", "Перейти к сегодня", "Go to today"),
                step("verify", "Проверить экран календаря", "Verify calendar screen"),
            ),
            verifierId = "calendar_today",
            recipeQueryRu = "Открой календарь на сегодня",
            recipeQueryEn = "Open the calendar for today",
        ),
    ) + crudVox("tasks", ScenarioArtifactKind.TASK, "задачу", "task") +
        crudVox("notes", ScenarioArtifactKind.NOTE, "заметку", "note")

    private fun media(): List<ScenarioDefinition> = listOf(
        "local_music",
        "streaming_music",
        "local_video",
        "streaming_video",
        "audiobooks",
    ).flatMap { category ->
        val id = "$category.play_pause_next"
        val notificationId = "$category.notification_controls"
        listOf(
            def(
                id = id,
                categoryId = category,
                titleRu = "Воспроизведение, пауза, следующее",
                titleEn = "Play, pause, next",
                prompt = "Запускает воспроизведение, ставит на паузу и переключает на следующее. " +
                    "После проверки воспроизведение останавливается.",
                promptEn = "Plays, pauses and skips to the next item. Playback is paused afterwards.",
                steps = listOf(
                    OPEN,
                    step("play", "Воспроизвести", "Play"),
                    step("pause", "Пауза", "Pause"),
                    step("next", "Следующее", "Next"),
                ),
                verifierId = "media_state",
                mutating = true,
                artifact = ScenarioArtifactKind.MEDIA,
                cleanupScenarioId = "$category.pause",
            ),
            def(
                id = notificationId,
                categoryId = category,
                titleRu = "Кнопки в медиа-уведомлении",
                titleEn = "Media notification controls",
                prompt = "Запускает воспроизведение, открывает шторку уведомлений и проверяет " +
                    "паузу / воспроизведение через медиа-уведомление пакета. Не читает узлы экрана вслух.",
                promptEn = "Starts playback, opens the notification shade, and verifies pause / play " +
                    "via the package media notification. Does not TTS-read screen nodes.",
                steps = listOf(
                    OPEN,
                    step("play", "Воспроизвести", "Play"),
                    step("shade", "Открыть шторку", "Open notification shade"),
                    step("pause", "Пауза в уведомлении", "Pause in notification"),
                    step("play_notif", "Воспроизвести в уведомлении", "Play in notification"),
                    step("pause_again", "Пауза снова", "Pause again"),
                    step("dismiss", "Закрыть шторку", "Dismiss shade"),
                ),
                verifierId = "media_notification",
                mutating = true,
                artifact = ScenarioArtifactKind.MEDIA,
                cleanupScenarioId = "$category.pause",
            ),
            def(
                id = "$category.pause",
                categoryId = category,
                titleRu = "Остановить воспроизведение",
                titleEn = "Pause playback",
                prompt = "Ставит на паузу воспроизведение, запущенное этим сценарием.",
                promptEn = "Pauses playback started by this run.",
                steps = listOf(step("pause", "Пауза", "Pause")),
                verifierId = "media_state",
                mutating = true,
                artifact = ScenarioArtifactKind.MEDIA,
                requiresScenarioId = id,
                cleanupOnly = true,
            ),
        )
    }

    private fun healthUtils(): List<ScenarioDefinition> = listOf(
        def(
            id = "maps.search_place",
            categoryId = "maps",
            titleRu = "Найти место на карте",
            titleEn = "Search a place on maps",
            prompt = "Открывает карты и ищет место. Навигация не запускается.",
            promptEn = "Opens maps and searches for a place. Navigation is not started.",
            steps = listOf(OPEN, SEARCH, BACK),
            verifierId = "search_field",
        ),
        def(
            id = "weather.read_temperature",
            categoryId = "weather",
            titleRu = "Прочитать температуру",
            titleEn = "Read current temperature",
            prompt = "Открывает приложение погоды и находит текущую температуру.",
            promptEn = "Opens the weather app and finds the current temperature.",
            steps = listOf(OPEN, step("verify", "Найти температуру", "Find temperature")),
            verifierId = "temperature",
        ),
        def(
            id = "health.open_read",
            categoryId = "health",
            titleRu = "Открыть сводку здоровья",
            titleEn = "Open health summary",
            prompt = "Открывает приложение здоровья и проверяет, что сводка отображается. Данные не меняются.",
            promptEn = "Opens the health app and checks that a summary is shown. No data is changed.",
            steps = listOf(OPEN, step("verify", "Проверить сводку", "Check summary")),
            verifierId = "content_visible",
        ),
        def(
            id = "blood_glucose.open_read",
            categoryId = "blood_glucose",
            titleRu = "Открыть глюкозу (чтение)",
            titleEn = "Open glucose (read-only)",
            prompt = "Открывает приложение глюкозы и проверяет, что показания отображаются. Данные не меняются.",
            promptEn = "Opens the glucose app and checks that readings are shown. No data is changed.",
            steps = listOf(OPEN, step("verify", "Проверить показания", "Check readings")),
            verifierId = "content_visible",
        ),
    )

    private fun nosendCompose(categoryId: String, ruApp: String, enApp: String) = def(
        id = "$categoryId.open_compose_nosend",
        categoryId = categoryId,
        titleRu = "Поиск и экран сообщения без отправки",
        titleEn = "Search and compose without sending",
        prompt = "Открывает $ruApp, выполняет поиск, открывает экран нового сообщения и " +
            "возвращается назад. Сообщение не отправляется.",
        promptEn = "Opens $enApp, runs a search, opens the new-message screen and goes back. " +
            "Nothing is sent.",
        steps = listOf(
            OPEN,
            SEARCH,
            step("compose", "Открыть экран сообщения", "Open compose screen"),
            BACK,
        ),
        verifierId = "compose_screen",
    )

    private fun crudVox(
        categoryId: String,
        kind: ScenarioArtifactKind,
        kindRu: String,
        kindEn: String,
    ): List<ScenarioDefinition> {
        val create = "$categoryId.create"
        val delete = "$categoryId.delete"
        return listOf(
            def(
                id = create,
                categoryId = categoryId,
                titleRu = "Создать $kindRu «Vox тест»",
                titleEn = "Create «Vox тест» $kindEn",
                prompt = "Создаёт тестовую $kindRu «$VOX_TEST_LABEL» в Vox и проверяет её.",
                promptEn = "Creates a test $kindEn «$VOX_TEST_LABEL» in Vox and verifies it.",
                steps = listOf(
                    step("create", "Создать", "Create"),
                    step("verify", "Проверить", "Verify"),
                ),
                verifierId = "local_item",
                mutating = true,
                artifact = kind,
                cleanupScenarioId = delete,
                createsArtifactLabel = VOX_TEST_LABEL,
            ),
            def(
                id = "$categoryId.edit",
                categoryId = categoryId,
                titleRu = "Изменить $kindRu «Vox тест»",
                titleEn = "Edit «Vox тест» $kindEn",
                prompt = "Изменяет тестовую $kindRu «$VOX_TEST_LABEL», созданную этим запуском.",
                promptEn = "Edits the «$VOX_TEST_LABEL» test $kindEn created by this run.",
                steps = listOf(
                    step("edit", "Изменить", "Edit"),
                    step("verify", "Проверить", "Verify"),
                ),
                verifierId = "local_item",
                mutating = true,
                artifact = kind,
                requiresScenarioId = create,
            ),
            def(
                id = delete,
                categoryId = categoryId,
                titleRu = "Удалить $kindRu «Vox тест»",
                titleEn = "Delete «Vox тест» $kindEn",
                prompt = "Удаляет только тестовую $kindRu «$VOX_TEST_LABEL», созданную этим запуском.",
                promptEn = "Deletes only the «$VOX_TEST_LABEL» test $kindEn created by this run.",
                steps = listOf(
                    step("delete", "Удалить", "Delete"),
                    step("verify", "Проверить удаление", "Verify deletion"),
                ),
                verifierId = "local_item",
                mutating = true,
                artifact = kind,
                requiresScenarioId = create,
                deletesArtifactLabel = VOX_TEST_LABEL,
            ),
        )
    }

    private val OPEN = step("open", "Открыть приложение", "Open app", "open_app")
    private val SEARCH = step("search", "Выполнить поиск", "Run search")
    private val BACK = step("back", "Вернуться назад", "Go back", "navigate_back")
    private val FIND_ALARM = step(
        "find",
        "Найти тестовый будильник",
        "Find test alarm",
        "safe vertical scroll",
    )

    private fun def(
        id: String,
        categoryId: String,
        titleRu: String,
        titleEn: String,
        prompt: String,
        promptEn: String,
        steps: List<ScenarioStep>,
        verifierId: String? = null,
        mutating: Boolean = false,
        cleanupScenarioId: String? = null,
        createsArtifactLabel: String? = null,
        deletesArtifactLabel: String? = null,
        artifact: ScenarioArtifactKind? = null,
        requiresScenarioId: String? = null,
        cleanupOnly: Boolean = false,
        recipeQueryRu: String? = null,
        recipeQueryEn: String? = null,
    ): ScenarioDefinition = ScenarioDefinition(
        id = id,
        categoryId = categoryId,
        titleRu = titleRu,
        titleEn = titleEn,
        type = ScenarioType.BUILTIN,
        enabledDefault = !cleanupOnly,
        prompt = prompt,
        promptEn = promptEn,
        steps = steps,
        verifierId = verifierId,
        mutating = mutating,
        cleanupScenarioId = cleanupScenarioId,
        createsArtifactLabel = createsArtifactLabel,
        deletesArtifactLabel = deletesArtifactLabel,
        artifact = artifact,
        requiresScenarioId = requiresScenarioId,
        cleanupOnly = cleanupOnly,
        recipeQueryRu = recipeQueryRu,
        recipeQueryEn = recipeQueryEn,
    )

    private fun step(
        id: String,
        titleRu: String,
        titleEn: String,
        hint: String? = null,
    ) = ScenarioStep(id, titleRu, titleEn, hint)
}
