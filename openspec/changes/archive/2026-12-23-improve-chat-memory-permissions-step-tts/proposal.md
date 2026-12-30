# Proposal: chat spacing, Memory tab, Permissions UX, ICU regex, step TTS

## Why

По скриншотам и крашам на устройстве (Xiaomi 17 / Android 16 / TalkBack, Vox 0.9.1):

1. Пузыри чата почти слипаются; последнее сообщение прилипает к composer / нижнему меню.
2. «Память» — тесная выпадающая панель поверх чата; «Очистить чат» спрятан внутри.
3. «Разрешения» — две большие карточки, «Готово — Готово», нет мгновенного статуса, низ упирается в gesture bar.
4. Краш `UserFacingSpeechSanitizer`: Android ICU отклоняет неэкранированные `}` / `]` в `Regex`, класс не грузится → `NoClassDefFoundError` на любом turn / TTS.
5. Шаги автоматизации не озвучиваются вслух (или срываются из‑за краша sanitizer / drop при `!ttsReady`), хотя трекер и formatter уже есть.

## What Changes

1. **Чат** — увеличить вертикальные интервалы внутри группы (~8.dp) и между отправителями (~14.dp); `contentPadding` снизу + зазор к composer (~12–16.dp); сохранить IME-контракт PR #22.
2. **Память** — 4-я вкладка в капсуле + полноценный экран (добавление / список / удаление с подтверждением / empty state); убрать dropdown из шапки чата; «Очистить чат» — действие в шапке с подтверждением.
3. **Разрешения** — отдельные блоки с status-пилюлями, сводка «N из M», акцентные кнопки только для неподключённых, `navigationBarsPadding`, подсказка HyperOS только в блоке a11y.
4. **ICU regex** — экранировать литералы в `UserFacingSpeechSanitizer` и проаудировать все `Regex` / `Pattern.compile`; регрессионный тест на неэкранированные `}`/`]`.
5. **Озвучка шагов** — гарантировать TTS на путях Voice / Chat / Test: retry если TTS ещё не ready, явный ignore `UTTERANCE_STEP` для auto-listen, диагностика `TTS`/`ActionStep`, человеческие фразы без техдампов.
6. **План при прерывании** — при старте задачи сразу писать `IN_PROGRESS` в Plan; при автопаузе / ручной паузе / ошибке / отмене корутины / cancel сессии всегда персистить `PAUSED` с `lastCompletedStep`; не глотать новый старт, если трекер застрял в `PAUSED`; логировать в `VoxDebugLog`; не считать systemui/свой пакет вмешательством.

## Capabilities

- `chat-ui` (modify) — отступы пузырей, Memory page, clear-chat confirm
- `app-navigation` (modify) — 4 вкладки: Чат / План / Память / Настройки
- `action-transparency` (modify) — надёжная озвучка шагов + диагностика TTS
- `task-plan` (modify) — персист Plan на старте и любом прерывании
- `agent-tools` (modify) — ICU-safe speech sanitizer (смежно с TTS / history)

## Impact

Compose UI (`ChatScreen`, `SetupScreen`, `MemoryScreen`, `TelegramBottomBar`, `VoxNavigation`), `UserFacingSpeechSanitizer`, `AgentSessionController.speakStepPhrase`, unit + Release E2E. Не мержить без зелёных `lintDebug` / `testDebugUnitTest` / `assembleDebug` и `releaseE2eSmokeTest` ×2.
