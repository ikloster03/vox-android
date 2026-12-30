# Proposal: fix call_contact terminal handoff

## Why

На Vox 0.17.1 (Xiaomi 17 / HyperOS / Android 16) после успешного `call_contact` («Позвони моей жене») звонок уже начат через dialer, но ReAct-цикл делает ещё один `I/LLM: request`, который висит ~60 с во время разговора. Пока цикл не завершён:

- синяя рамка `ActionOverlay` («Позвонить: …») остаётся на экране;
- лист `OverlayActivity` («Выполняю…») остаётся под dialer и после конца звонка;
- после ручного «Закрыть» рамка всё ещё orphaned, пока Home не триггерит `user intervention → auto-pause`;
- пост-turn TTS может говорить поверх активного звонка.

## What Changes

- Успешный `call_contact` (`ToolResult.Ok` после реального `ACTION_CALL` / `ACTION_DIAL`) **терминирует** ReAct сразу: ответ = человекочитаемый текст инструмента, **без** следующего LLM round-trip.
- Ошибка / нет permission / контакт не найден (`ToolResult.Err`) **не** терминальна — LLM может ответить / восстановиться как обычно.
- На handoff: `ActionStep`/`Plan` → `COMPLETED`, немедленный hide `ActionOverlay`, dismiss `OverlayActivity` (только из assist overlay), suppress post-turn TTS + stop in-flight step TTS; запись в `ChatMemoryStore` сохраняется.
- Явное «Закрыть» / Back на `OverlayActivity` чистит orphaned `ActionOverlay` и отменяет активный agent job. Обычный `onStop` (уход в dialer / `open_app`) **не** отменяет задачу.

## Capabilities

- `agent-tools` — терминальный handoff успешного `call_contact`
- `voice-overlay` — lifecycle overlay / ActionOverlay / TTS при звонке и явном dismiss

## Impact

Поведение голосового звонка и overlay на реальных устройствах. Safe-tool contract и Release E2E smoke не должны деградировать (ожидания `call_contact` обновляются под 0 extra LLM calls).
