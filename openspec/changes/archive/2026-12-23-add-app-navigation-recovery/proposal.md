# Proposal: add app navigation recovery fallback

## Why

На Xiaomi 17 (HyperOS / Android 16) в Vox 0.6.2 (602) при отправке в Telegram адаптер сдаётся, если приложение уже на неожиданном окне (модальный диалог, чужой чат, вложенный экран с `nodes≈4`). Вместо анализа контекста, `Back` или чистого перезапуска возвращается голая ошибка — ReAct-агент не получает данных, чтобы восстановиться.

## What Changes

1. **Context Inspection** — перед поиском чата проверять, открыт ли уже целевой чат (заголовок + поле сообщения); если да — сразу ввод и отправка.
2. **AppNavigationRecovery** (чистый хелпер в `feature-a11y`) — многоуровневый fallback:
   - уровень 1: `GLOBAL_ACTION_BACK` до 3 раз с settle ~400 мс и повторной проверкой;
   - уровень 2: `HOME` + clean relaunch (`NEW_TASK|CLEAR_TOP|RESET_TASK_IF_NEEDED`) и ровно 1 повтор попытки.
3. **Структурированный контекст сбоя** — при исчерпании попыток вернуть `pkg`, ключевые узлы и список шагов recovery.
4. **System prompt / `ui_action`** — инструкция агенту при неожиданном окне: `read_screen` → `navigate_back` / закрыть диалог / `open_app`, и только потом сообщать об ошибке.

## Capabilities

- `telegram-automation` — context inspection + recovery в TelegramAdapter
- `agent-tools` — structured failure context, `navigate_back`, system prompt

## Impact

Поведение `send_telegram_message`, `ui_action`, системного промпта ReAct. Release E2E остаётся детерминированным (моки LLM, без эмулятора).
