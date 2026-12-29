package ru.vox.assistant.data.scenarios

import ru.vox.core.data.scenarios.ScenarioType

/**
 * Versioned builtin Explorer scenario packs (RU/EN). Safe non-sending only.
 */
object BuiltinScenarioPacks {
    const val BUILTIN_PACK_VERSION = 1
    const val VOX_TEST_LABEL = "Vox тест"
    const val WORLD_CITY = "Токио"

    fun all(): List<ScenarioDefinition> = clocks() + communication() + planning() +
        media() + healthUtils()

    fun clocks(): List<ScenarioDefinition> = listOf(
        def(
            id = "clocks.alarm.create",
            categoryId = "clocks",
            titleRu = "Создать будильник «Vox тест»",
            titleEn = "Create «Vox тест» alarm",
            prompt = """
                Открой приложение часов. Создай разовый будильник примерно через 10 минут
                с меткой «$VOX_TEST_LABEL». Не удаляй другие будильники. Не отправляй
                сообщения. После создания убедись, что будильник виден в списке.
            """.trimIndent(),
            promptEn = """
                Open the clock app. Create a one-off alarm about 10 minutes from now
                labelled «$VOX_TEST_LABEL». Do not delete other alarms. Do not send
                messages. Verify the alarm appears in the list.
            """.trimIndent(),
            steps = listOf(
                step("open", "Открыть часы", "Open clock"),
                step("create", "Создать будильник", "Create alarm", "label=$VOX_TEST_LABEL"),
                step("verify", "Проверить в списке", "Verify in list", "AlarmGoalVerifier"),
            ),
            verifierId = "alarm_goal",
            mutating = true,
            cleanupScenarioId = "clocks.alarm.delete",
            createsArtifactLabel = VOX_TEST_LABEL,
        ),
        def(
            id = "clocks.alarm.edit",
            categoryId = "clocks",
            titleRu = "Изменить время «Vox тест»",
            titleEn = "Edit «Vox тест» alarm time",
            prompt = """
                В приложении часов найди будильник «$VOX_TEST_LABEL» и измени его время
                на +5 минут от текущего значения. Используй вертикальный список, не
                горизонтальный pager. Не трогай другие будильники.
            """.trimIndent(),
            promptEn = """
                In the clock app find alarm «$VOX_TEST_LABEL» and change its time by +5
                minutes. Prefer the vertical list over a horizontal pager. Do not touch
                other alarms.
            """.trimIndent(),
            verifierId = "alarm_goal",
            mutating = true,
        ),
        def(
            id = "clocks.alarm.disable",
            categoryId = "clocks",
            titleRu = "Выключить «Vox тест»",
            titleEn = "Disable «Vox тест» alarm",
            prompt = """
                Найди будильник «$VOX_TEST_LABEL» и выключи его через set_toggle /
                ensure_checked=false (идемпотентно). Проверь цель через AlarmGoalVerifier.
                Не удаляй будильник.
            """.trimIndent(),
            promptEn = """
                Find alarm «$VOX_TEST_LABEL» and turn it off via set_toggle /
                ensure_checked=false (idempotent). Verify with AlarmGoalVerifier.
                Do not delete the alarm.
            """.trimIndent(),
            steps = listOf(
                step("toggle", "set_toggle off", "set_toggle off", "set_toggle"),
                step("verify", "AlarmGoalVerifier", "AlarmGoalVerifier"),
            ),
            verifierId = "alarm_goal",
            mutating = true,
        ),
        def(
            id = "clocks.alarm.enable",
            categoryId = "clocks",
            titleRu = "Включить «Vox тест»",
            titleEn = "Enable «Vox тест» alarm",
            prompt = """
                Найди будильник «$VOX_TEST_LABEL» и включи его через set_toggle /
                ensure_checked=true (идемпотентно). Проверь AlarmGoalVerifier.
            """.trimIndent(),
            promptEn = """
                Find alarm «$VOX_TEST_LABEL» and turn it on via set_toggle /
                ensure_checked=true (idempotent). Verify with AlarmGoalVerifier.
            """.trimIndent(),
            verifierId = "alarm_goal",
            mutating = true,
        ),
        def(
            id = "clocks.alarm.delete",
            categoryId = "clocks",
            titleRu = "Удалить «Vox тест»",
            titleEn = "Delete «Vox тест» alarm",
            prompt = """
                Удали ТОЛЬКО будильник с меткой «$VOX_TEST_LABEL». Если такого будильника
                нет или нельзя однозначно идентифицировать — не удаляй ничего и сообщи.
                Никогда не удаляй другие будильники пользователя.
            """.trimIndent(),
            promptEn = """
                Delete ONLY the alarm labelled «$VOX_TEST_LABEL». If it is missing or
                cannot be positively identified, delete nothing and report that.
                Never delete other user alarms.
            """.trimIndent(),
            verifierId = "alarm_goal",
            mutating = true,
            deletesArtifactLabel = VOX_TEST_LABEL,
        ),
        def(
            id = "clocks.timer.start",
            categoryId = "clocks",
            titleRu = "Запустить таймер",
            titleEn = "Start timer",
            prompt = """
                Открой таймер в часах и запусти короткий таймер (около 1 минуты).
                Не отправляй сообщения и не меняй будильники.
            """.trimIndent(),
            promptEn = """
                Open the timer in the clock app and start a short timer (~1 minute).
                Do not send messages or change alarms.
            """.trimIndent(),
            mutating = true,
            cleanupScenarioId = "clocks.timer.stop",
        ),
        def(
            id = "clocks.timer.stop",
            categoryId = "clocks",
            titleRu = "Остановить таймер",
            titleEn = "Stop timer",
            prompt = "Останови активный таймер в приложении часов, если он запущен.",
            promptEn = "Stop the active timer in the clock app if it is running.",
            mutating = true,
        ),
        def(
            id = "clocks.stopwatch.start",
            categoryId = "clocks",
            titleRu = "Запустить секундомер",
            titleEn = "Start stopwatch",
            prompt = "Открой секундомер и запусти его. Не меняй будильники.",
            promptEn = "Open the stopwatch and start it. Do not change alarms.",
            mutating = true,
            cleanupScenarioId = "clocks.stopwatch.stop",
        ),
        def(
            id = "clocks.stopwatch.stop",
            categoryId = "clocks",
            titleRu = "Остановить секундомер",
            titleEn = "Stop stopwatch",
            prompt = "Останови секундомер, если он запущен, и при необходимости сбрось.",
            promptEn = "Stop the stopwatch if running and reset if needed.",
            mutating = true,
        ),
        def(
            id = "clocks.worldclock.add_city",
            categoryId = "clocks",
            titleRu = "Добавить город ($WORLD_CITY)",
            titleEn = "Add world clock city ($WORLD_CITY)",
            prompt = """
                Если в часах есть мировое время — добавь город «$WORLD_CITY», проверь что
                он появился. Если мировых часов нет — сообщи UNSUPPORTED, ничего не ломай.
                Не удаляй другие города пользователя в этом шаге.
            """.trimIndent(),
            promptEn = """
                If the clock app has world clock, add city «$WORLD_CITY» and verify it.
                If world clock is unavailable, report UNSUPPORTED. Do not remove other
                cities in this step.
            """.trimIndent(),
            mutating = true,
            cleanupScenarioId = "clocks.worldclock.remove_city",
            createsArtifactLabel = WORLD_CITY,
        ),
        def(
            id = "clocks.worldclock.remove_city",
            categoryId = "clocks",
            titleRu = "Удалить город ($WORLD_CITY)",
            titleEn = "Remove world clock city ($WORLD_CITY)",
            prompt = """
                Удали ТОЛЬКО город «$WORLD_CITY» из мировых часов, если он есть и однозначно
                идентифицируется. Иначе ничего не удаляй и сообщи.
            """.trimIndent(),
            promptEn = """
                Remove ONLY city «$WORLD_CITY» from world clock if present and positively
                identified. Otherwise delete nothing and report.
            """.trimIndent(),
            mutating = true,
            enabledDefault = false,
            deletesArtifactLabel = WORLD_CITY,
        ),
    )

    private fun communication(): List<ScenarioDefinition> = listOf(
        nosendCompose("messenger", "messenger.open_compose_nosend", "мессенджер", "messenger"),
        nosendCompose("sms", "sms.open_compose_nosend", "SMS", "SMS"),
        nosendCompose("mail", "mail.open_compose_nosend", "почту", "mail"),
        def(
            id = "calls.open_search_nocall",
            categoryId = "calls_contacts",
            titleRu = "Поиск контакта без звонка",
            titleEn = "Search contact without calling",
            prompt = """
                Открой контакты/телефон, найди поле поиска и введи тестовый запрос «Vox».
                НЕ звони и не пиши сообщения. Вернись назад.
            """.trimIndent(),
            promptEn = """
                Open contacts/phone, find search, type test query «Vox».
                Do NOT place a call or send messages. Go back.
            """.trimIndent(),
        ),
        def(
            id = "browser.open_and_read_title",
            categoryId = "browser",
            titleRu = "Открыть URL и прочитать заголовок",
            titleEn = "Open URL and read title",
            prompt = """
                Открой браузер по умолчанию, перейди на https://example.com и прочитай
                заголовок страницы. Ничего не отправляй и не логинься.
            """.trimIndent(),
            promptEn = """
                Open the default browser, go to https://example.com and read the page
                title. Do not send anything or sign in.
            """.trimIndent(),
        ),
    )

    private fun planning(): List<ScenarioDefinition> = listOf(
        def(
            id = "calendar.open_today",
            categoryId = "calendar",
            titleRu = "Открыть сегодняшний день",
            titleEn = "Open today's calendar view",
            prompt = """
                Открой календарь и покажи сегодняшний день/расписание.
                Не создавай и не удаляй события.
            """.trimIndent(),
            promptEn = """
                Open the calendar and show today's day/agenda view.
                Do not create or delete events.
            """.trimIndent(),
        ),
        crudVox(
            id = "tasks.crud_test",
            categoryId = "tasks",
            titleRu = "Создать/изменить/удалить задачу «Vox тест»",
            titleEn = "Create/edit/delete «Vox тест» task",
            kindRu = "задачу",
            kindEn = "task",
        ),
        crudVox(
            id = "notes.crud_test",
            categoryId = "notes",
            titleRu = "Создать/изменить/удалить заметку «Vox тест»",
            titleEn = "Create/edit/delete «Vox тест» note",
            kindRu = "заметку",
            kindEn = "note",
        ),
    )

    private fun media(): List<ScenarioDefinition> = listOf(
        mediaPlay("local_music", "local_music.play_pause_next", "локальной музыки", "local music"),
        mediaPlay("streaming_music", "streaming_music.play_pause_next", "стриминга музыки", "music streaming"),
        mediaPlay("local_video", "local_video.play_pause_next", "локального видео", "local video"),
        mediaPlay("streaming_video", "streaming_video.play_pause_next", "стриминга видео", "video streaming"),
        def(
            id = "audiobooks.play_pause",
            categoryId = "audiobooks",
            titleRu = "Play/pause аудиокниги",
            titleEn = "Audiobook play/pause",
            prompt = """
                Открой приложение аудиокниг, воспроизведи и поставь на паузу.
                Ничего не покупай и не делитесь.
            """.trimIndent(),
            promptEn = """
                Open the audiobooks app, play then pause.
                Do not purchase or share.
            """.trimIndent(),
            mutating = true,
        ),
    )

    private fun healthUtils(): List<ScenarioDefinition> = listOf(
        def(
            id = "maps.search_place",
            categoryId = "maps",
            titleRu = "Найти место на карте",
            titleEn = "Search a place on maps",
            prompt = """
                Открой карты и найди место «Красная площадь». Не запускай навигацию,
                не делитесь геопозицией публично.
            """.trimIndent(),
            promptEn = """
                Open maps and search for «Red Square». Do not start turn-by-turn
                navigation or publicly share location.
            """.trimIndent(),
        ),
        def(
            id = "weather.read_temperature",
            categoryId = "weather",
            titleRu = "Прочитать температуру",
            titleEn = "Read current temperature",
            prompt = """
                Открой приложение погоды и прочитай текущую температуру.
                Ничего не публикуй и не отправляй.
            """.trimIndent(),
            promptEn = """
                Open the weather app and read the current temperature.
                Do not post or send anything.
            """.trimIndent(),
        ),
        def(
            id = "health.open_read",
            categoryId = "health",
            titleRu = "Открыть сводку здоровья",
            titleEn = "Open health summary",
            prompt = """
                Открой приложение здоровья и прочитай сводку на главном экране.
                Не меняй данные и не делитесь ими.
            """.trimIndent(),
            promptEn = """
                Open the health app and read the home summary.
                Do not change or share data.
            """.trimIndent(),
        ),
        def(
            id = "blood_glucose.open_read",
            categoryId = "blood_glucose",
            titleRu = "Открыть глюкозу (чтение)",
            titleEn = "Open glucose (read-only)",
            prompt = """
                Открой приложение глюкозы и прочитай последнее значение, если видно.
                Не вводи новые измерения и не отправляй данные.
            """.trimIndent(),
            promptEn = """
                Open the blood glucose app and read the latest value if visible.
                Do not enter new readings or send data.
            """.trimIndent(),
        ),
    )

    private fun nosendCompose(
        categoryId: String,
        id: String,
        ruApp: String,
        enApp: String,
    ): ScenarioDefinition = def(
        id = id,
        categoryId = categoryId,
        titleRu = "Открыть черновик без отправки ($ruApp)",
        titleEn = "Open compose without sending ($enApp)",
        prompt = """
            Открой $ruApp, найди чат/контакт через поиск (например «Vox»), открой экран
            написания сообщения, затем вернись НАЗАД. НИЧЕГО НЕ ОТПРАВЛЯЙ.
        """.trimIndent(),
        promptEn = """
            Open $enApp, search a chat/contact (e.g. «Vox»), open the compose screen,
            then go BACK. Do NOT send anything.
        """.trimIndent(),
    )

    private fun mediaPlay(
        categoryId: String,
        id: String,
        ruApp: String,
        enApp: String,
    ): ScenarioDefinition = def(
        id = id,
        categoryId = categoryId,
        titleRu = "Play / pause / next ($ruApp)",
        titleEn = "Play / pause / next ($enApp)",
        prompt = """
            Открой приложение $ruApp, воспроизведи, поставь на паузу, нажми next если есть.
            Ничего не покупай, не загружай и не делись.
        """.trimIndent(),
        promptEn = """
            Open the $enApp app, play, pause, and press next if available.
            Do not purchase, download, or share.
        """.trimIndent(),
        mutating = true,
    )

    private fun crudVox(
        id: String,
        categoryId: String,
        titleRu: String,
        titleEn: String,
        kindRu: String,
        kindEn: String,
    ): ScenarioDefinition = def(
        id = id,
        categoryId = categoryId,
        titleRu = titleRu,
        titleEn = titleEn,
        prompt = """
            Создай $kindRu с заголовком «$VOX_TEST_LABEL», измени текст/описание, затем
            удали ТОЛЬКО этот тестовый элемент. Не трогай другие записи пользователя.
        """.trimIndent(),
        promptEn = """
            Create a $kindEn titled «$VOX_TEST_LABEL», edit it, then delete ONLY that
            test item. Do not touch other user records.
        """.trimIndent(),
        mutating = true,
        createsArtifactLabel = VOX_TEST_LABEL,
        deletesArtifactLabel = VOX_TEST_LABEL,
    )

    private fun def(
        id: String,
        categoryId: String,
        titleRu: String,
        titleEn: String,
        prompt: String,
        promptEn: String = prompt,
        steps: List<ScenarioStep> = emptyList(),
        verifierId: String? = null,
        mutating: Boolean = false,
        cleanupScenarioId: String? = null,
        createsArtifactLabel: String? = null,
        deletesArtifactLabel: String? = null,
        enabledDefault: Boolean = true,
    ): ScenarioDefinition = ScenarioDefinition(
        id = id,
        categoryId = categoryId,
        titleRu = titleRu,
        titleEn = titleEn,
        type = ScenarioType.BUILTIN,
        enabledDefault = enabledDefault,
        prompt = prompt,
        promptEn = promptEn,
        steps = steps,
        verifierId = verifierId,
        mutating = mutating,
        cleanupScenarioId = cleanupScenarioId,
        createsArtifactLabel = createsArtifactLabel,
        deletesArtifactLabel = deletesArtifactLabel,
    )

    private fun step(
        id: String,
        titleRu: String,
        titleEn: String,
        hint: String? = null,
    ) = ScenarioStep(id, titleRu, titleEn, hint)
}
