# Proposal: fix Xiaomi overlay a11y / time / weather / TTS barge-in

## Why

На Xiaomi 17 (HyperOS, Android 16, TalkBack) в Vox 0.6.0 зафиксированы четыре связанных регрессии:

1. Ответ «Сейчас 11:38» при системных часах 12:31 (модель опирается на историю, а не на свежее время).
2. `read_screen` → `[]` пока открыт overlay, хотя под ним видно приложение (Погода); после `Overlay.onStop` дерево сразу появляется. Модель при этом говорит, что «инструмента погоды нет».
3. Telegram «Избранное»: после gesture-tap чтение UI идёт через `rootInActiveWindow` (оверлей), а не через окно приложения.
4. Повторный вызов цифрового помощника не останавливает TTS; 12с TTS fallback включает микрофон посреди длинной фразы → echo / двойной `listen-again`.

## What Changes

- Усилить промпт и hallucination-guard: на вопросы о времени/погоде всегда вызывать `get_current_time` / `get_weather`, игнорировать устаревшие фразы из истории.
- Улучшить выбор a11y-окна под overlay: сортировка по `layer` + типу, пропуск пустых деревьев и пакета Vox; логировать `pkg` / `windows`; расширить `ScreenDistiller` (`hintText` / `stateDescription` / `paneTitle`).
- `TelegramAdapter.liveNodes` → тот же preferred-root путь, что и клики; settle после тапа по чату.
- Barge-in: на `fromAssist` / «Слушать снова» немедленно `tts.stop()`, отмена fallback job, один чистый STT-старт; динамический TTS fallback с проверкой `isSpeaking`.

## Capabilities

- `voice-overlay` — barge-in при повторном вызове
- `stt-tts` — динамический TTS done fallback
- `agent-tools` — time/weather corrective retry
- `weather-notes` — всегда `get_weather` при погодных вопросах
- `telegram-automation` — чтение дерева под overlay

## Impact

Поведение оверлея, a11y snapshots, Telegram send, TTS/STT loop. Release E2E smoke должен остаться детерминированным (моки LLM/weather).
