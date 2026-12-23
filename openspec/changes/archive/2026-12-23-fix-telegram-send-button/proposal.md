# Proposal: fix Telegram send button after SET_TEXT

## Why

На Xiaomi 17 (HyperOS, Android 16, TalkBack) в Vox 0.6.1 при `send_telegram_message` в Telegram Web (`org.telegram.messenger.web`):

1. Чат открывается, текст «Привет! Как дела?» успешно вставляется в поле ввода (кнопка Send уже видна на скрине).
2. Кнопка «Отправить» **не кликается**: после `ACTION_SET_TEXT` адаптер ждёт ~200 мс, один раз ищет узел по `"отправить"`/`"send"`, не находит и сдаётся — **ни одного `click` по Send**.
3. TalkBack кнопку видит и нажимает: в Telegram mic→Send анимируется, узел часто без текста / с `contentDescription` / клик на родителе, либо появляется позже 200 мс.
4. Бонус: после `ERROR_NO_MATCH` STT ротирует на `io.homeassistant.companion.android.minimal` и трижды падает с `ERROR_CLIENT` / `ERROR_INSUFFICIENT_PERMISSIONS`.

## What Changes

- После ввода текста — **polling** появления кнопки Send (~1.2–1.5 с, шаг 150–200 мс).
- Поиск Send: `contentDescription` / `text` / `viewId` (`отправить`, `send`, …), затем **геометрический fallback** справа от непустого `EditText` на той же горизонтальной строке.
- Bounds в `ScreenDistiller.DistilledNode` для геометрии; клик через существующую цепочку `ACTION_CLICK` → parent → `dispatchGesture`.
- Диагностический лог `I/Telegram: sendButton matched=… method=desc|bounds` (и ряд узлов при промахе).
- STT: исключить явно не-STT пакеты (Home Assistant); на `ERROR_INSUFFICIENT_PERMISSIONS` сразу ротировать сервис, без same-service retry.

## Capabilities

- `telegram-automation` — надёжный Send после SET_TEXT
- `stt-tts` — ротация / фильтр RecognitionService

## Impact

Поведение Telegram send и STT rotation. Release E2E smoke остаётся детерминированным (моки LLM/network, без эмулятора).
