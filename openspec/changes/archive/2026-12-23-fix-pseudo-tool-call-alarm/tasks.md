# Tasks: fix-pseudo-tool-call-alarm

## 1. OpenSpec
- [x] proposal.md / tasks.md / capability deltas
- [x] `openspec validate --strict`

## 2. Pseudo-execution detector + orchestrator guard
- [x] Детектор сырых команд (`click N`, `open_app` текстом, `Открыто:`/`Opened:` …)
- [x] `looksLikeAlarmOrTimerRequest` + nudge reminder
- [x] Single retry-nudge в `runReactLoop` при `tools=[]` + псевдо-текст
- [x] После неудачного retry — локализованная ошибка (не COMPLETED/«Готово»)
- [x] Unit tests: детектор + retry + fail-closed

## 3. Chat history sanitization
- [x] Не писать сырые `click`/`type`/`open_app` в `ChatMemoryStore.appendTurn`
- [x] Фильтровать отравленные assistant-реплики в `recentMessagesForLlm` / load
- [x] Unit tests на сохранение и LLM-контекст

## 4. Native set_alarm / set_timer
- [x] `BuiltinTools.SET_ALARM` / `SET_TIMER` + wiring в `AssistRuntime`
- [x] `AlarmClock` intents + `com.android.alarm.permission.SET_ALARM`
- [x] System prompt RU/EN: требовать tool calls, запрет имитации `click`/`Открыто`
- [x] Unit tests на registry / routing / arg parse

## 5. Human tool outputs
- [x] `ui_action` → человекочитаемый Ok (не `click 27`)
- [x] `fallbackFromTools` не склеивает сырые команды в ответ

## 6. Diagnostics memory/context dump
- [x] `MemoryContextDump` formatter (facts, recipes, default apps, recent chat)
- [x] Include in diagnostic export + separate copy button (EN/RU strings)
- [x] No API keys / secrets in dump
- [x] Unit test for dump formatting; StringsParity covers new keys

## 7. Verification
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
