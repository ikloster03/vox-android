# Proposal: fix Telegram Send click, TTS screen dumps, confirmation policy

## Why

На Xiaomi 17 (HyperOS / Android 16) после Vox 0.6.3 (PR #19) при `send_telegram_message` в Telegram Web:

1. **Send кликается, но не срабатывает.** Finder находит кнопку (`method=bounds`, id=12), однако `performSemanticClick` возвращает `false` **без** `dispatchGesture` tap. Причина: rematch узла сравнивает `snap.text` с `DistilledNode.text` из `spokenText()` — для узлов только с `contentDescription` (mic/Send «Записать голосовое сообщение») rematch падает, и gesture fallback не вызывается. Даже при успешном rematch `ACTION_CLICK` на кастомном Send часто даёт `false` и должен обязательно переходить на gesture.

2. **TTS зачитывает дамп экрана.** После исчерпания recovery `ScreenFailureContext` (`pkg=…; узлы=[…]; recovery=[…]`) попадает в ответ инструмента и озвучивается пользователю.

3. **Лишнее подтверждение.** `send_telegram_message` всегда `SENSITIVE`, даже когда пользователь явно сказал «через Telegram». Подтверждение нужно для удаления и для уточнения канала, когда канал не назван.

## What Changes

- Fix rematch (`spokenText` / bounds) + гарантированный `ACTION_CLICK=false → gesture tap` с логом; TelegramAdapter: проверка очистки EditText + 1 gesture retry.
- Санитизация TTS/user-facing: `ScreenFailureContext` только для LLM/логов; краткая фраза пользователю.
- Confirmation: `send_telegram_message` → SAFE; `forget_fact` → SENSITIVE; системный промпт — явный канал / уточнение канала / delete always confirm.
- Bonus STT: исключить `ai.x.grok.bot` / `com.anthropic.claude` из auto-rotation.

## Capabilities

- `telegram-automation` — click rematch + Send gesture retry
- `agent-tools` — confirmation policy + TTS/user-facing sanitize + prompt
- `stt-tts` — non-STT AI packages
- `voice-overlay` — TTS never speaks screen dumps

## Impact

Поведение клика Send, озвучки ошибок, политики подтверждений и STT ranking. Release E2E остаётся детерминированным.
