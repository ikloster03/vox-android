# Proposal: fix STT microphone lifecycle

## Why

После завершения задачи (и озвучки TTS) overlay снова включает микрофон (`PostTtsAutoListenPolicy` → `startListening`). Случайная речь вокруг уходит в агент как новая задача или «продолжение». При закрытии ассистента / уходе с экрана чата запоздавшие `onResults` всё ещё могут доставляться, потому что `stopListening` не инвалидирует session generation, а `onResults`/`onPartialResults` не проверяют токен сессии.

## What Changes

- **Строгое правило микрофона**: STT слушает только пока overlay открыт в режиме голосового ввода задачи/подтверждения, либо пользователь явно нажал микрофон на переднем плане Чата.
- **Нет авто-listen после финального ответа / TTS задачи**: `shouldAutoListen` для обычного reply всегда `false`. «Слушать снова» и повторный вызов ассистента остаются явными стартами.
- **Подтверждение**: auto-listen после TTS **только** когда `awaitingConfirmation` (активный ввод подтверждения, не продолжение после «Готово»).
- **Мгновенный stop+destroy** при закрытии overlay / `onHide` / `onStop` / dispose чата / приёме финальной фразы в агент; отмена restart-корутин; abandon audio focus.
- **Generation gate**: invalidate session на stop/destroy; drop late `onResults` / `onPartialResults` / `onError` без отправки в агент и без повторного `startListening`; логи `STT: stop reason=…`, `STT: drop late result`, `STT: destroy`.

## Capabilities

- `voice-overlay` — убрать post-task auto-listen; stop on dismiss/hide; gate late results
- `stt-tts` — session invalidation на stop; drop late SpeechRecognizer callbacks

## Impact

Поведение голосового цикла overlay/chat. Release E2E smoke обновляется под «нет auto-listen после финального TTS»; confirmation path сохраняется. Не трогает signing, TalkBack coexistence, confirmation honesty.
