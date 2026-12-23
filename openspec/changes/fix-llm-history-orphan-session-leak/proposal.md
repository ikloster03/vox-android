# Proposal: fix LLM chat-history orphan + stale-session leak

## Why

На Vox 0.17.2 пользователь сказал «Поставь будильник на 20:23», будильник поставился, а затем ассистент **позвонил жене**. Диагностика и дамп памяти показывают:

1. Ранее (17:21) запрос «Позвони моей жене» был отменён/оборван по таймауту (~60 с) на 0.17.1 → в `ChatMemoryStore` остался **orphaned `user` turn без `assistant`**.
2. Через ~2 часа новый запрос про будильник.
3. `recentMessagesForLlm` отдал DeepSeek два подряд `user` сообщения (старый звонок + будильник).
4. Модель в том же ReAct-ходе вызвала `search_contacts` + `set_alarm`, а позже `call_contact(Жена ❤️)`.

Это критический safety/context-leak: отменённые и устаревшие команды не должны попадать в активный LLM-контекст как «ещё не выполненные» запросы.

## What Changes

1. **Sanitize LLM history** — перед отправкой в LLM оставлять только завершённые пары `user → assistant`; orphaned/unanswered `user` turns (в т.ч. из старых `chat_history.json`) не кормить модели. Текущий запрос добавляется отдельно и остаётся единственным unanswered `user`.
2. **Session recency window (15 min)** — для LLM-контекста (не UI-лога) отбрасывать turns из «протухшей» сессии: если разрыв с текущим запросом или между соседними turns > 15 минут. Follow-up внутри активной сессии сохраняется.
3. **Cancel/fail write-path** — при cancel/timeout/abort записывать короткий assistant-маркер («Отменено.»), чтобы не копить orphans; read-time sanitize остаётся страховкой.
4. **System prompt** — явно: исполнять только **последнее** (текущее) сообщение пользователя; прошлые turns — фон, не доделывать старые звонки/SMS/удаления/будильники.

## Capabilities

- `agent-tools` — LLM history sanitize, session recency, system-prompt rule, cancel marker

## Impact

`ChatMemoryStore.recentMessagesForLlm`, `AgentSessionController` (cancel/abort), `AgentOrchestrator` / `AgentSystemPrompts` (RU+EN), unit-тесты. UI chat / memory dump остаются полными. Release E2E без изменений сценариев (моки LLM).
