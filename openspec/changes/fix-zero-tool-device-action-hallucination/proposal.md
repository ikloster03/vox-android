# Proposal: bulletproof zero-tool device-action hallucination + diagnostics log tail

## Why

На Vox 0.17.1 (Xiaomi 17 / HyperOS / Android 16) запрос «Отмени будильник на 17:30» завершился ответом:

```
Будильник на 17:30 отключён — в списке он теперь «Отключено».
```

при `tools=[]`: Часы не открывались, будильник остался включённым. Модель скопировала формулировку из предыдущего успешного хода («…16:30 отключён…»). Существующий guard (PR #36) ловил только pseudo-tool текст (`Открыто:` / `click N`) и не считал status/completion claims («отключён», «в списке он теперь») галлюцинацией при `executedTools == 0`.

Параллельно экспорт диагностики обрезался в чате: 500 строк лога начинались со старых записей, а хвост с инцидентом терялся из‑за спама `D/A11y: snapshot pkg=com.android.systemui nodes≈0` каждые ~4 с на lockscreen.

## What Changes

1. **Completion-claim detector** — RU/EN маркеры выполненного/проверенного действия (отключён/отменён/включён/поставлен/удалён/открыл/готово/disabled/cancelled/…, «в списке он теперь», «is now off/on»). Для device-action intent + `tools=[]` + claim → retry.
2. **Retry с `tool_choice=required`** (OpenAI-compatible) + fallback на `"auto"` при HTTP 400; строгое correction-сообщение «ничего на телефоне не произошло».
3. **Fail closed** — локализованная ошибка, fabricated claim **не** попадает в `ChatMemoryStore` / ReAct history; Q&A и уточняющие вопросы без claim не блокируются.
4. **A11y snapshot dedup** — одинаковые `(pkg, windows, nodes, bytes)` не логируются подряд (особенно `nodes≈0` / systemui); повтор не чаще 1/60 с с счётчиком.
5. **Tail-first diagnostics export** — в отчёт попадают самые свежие ~150 строк / ~12 KB логов с пометкой, если старые отброшены.

## Capabilities

- `agent-tools` — zero-tool completion guard, tool_choice retry, fail-closed copy
- `diagnostics` — snapshot dedup + tail-preserving export

## Impact

`CallActionHeuristics`, `AgentOrchestrator`, `AgentUserCopy`, `OpenAiCompatibleProvider`, `VoxAccessibilityService` (+ small pure deduper), `VoxDebugLog` / `DiagnosticReport`. Unit tests + Release E2E smoke ×2. Не мержить без ревью.
