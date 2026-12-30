# Proposal: On-Device Self-Check mode (Режим проверки)

## Why

После каждого релиза пользователь должен уметь одним тапом на телефоне прогнать безопасную E2E-проверку всех подсистем Vox и поделиться **строго обезличенным** отчётом с AI-агентом для диагностики — без утечки задач, заметок, памяти, чата, контактов, SMS, ключей API и сырого текста экранов.

## What Changes

1. **Settings entry** — «Режим проверки» / «Self-Check» рядом с App Explorer: экран прогресса, «Запустить проверку» / «Остановить», сводка и «Поделиться отчётом».
2. **Safe check suite** — недеструктивные проверки permissions/a11y/overlay, synthetic CRUD Tasks/Notes с cleanup в `finally`, Plan integrity + `get_current_time`, Memory counts-only, TTS/STT readiness, LLM config (без ключей), safe Settings/Clock navigation + structural `read_screen` metrics.
3. **`SelfCheckRedactor`** — обязательный PII/secret redaction для каждой секции и каждой строки экспортируемого файла; unit-тесты на нулевые утечки.
4. **Report export** — `vox-self-check-YYYYMMDD-HHmmss.txt` в cache через FileProvider + Share sheet (паттерн Notes).

## Capabilities

- `self-check` (new) — runner, statuses, redactor, report, UI, share
- `diagnostics` (modify) — anonymized self-check export path alongside existing dumps
- `app-navigation` (modify) — Settings hub destination for Self-Check
- `compact-list-ui` (modify) — compact ≤2-line check rows
- `i18n` (modify) — RU/EN strings for Self-Check UI

## Impact

`:core-debug` (redactor + report formatter pure logic); `:app` (runner orchestration, UI, nav, FileProvider path); unit tests; Release E2E must stay green. Не мержить без `openspec validate --strict`, `lintDebug` / `testDebugUnitTest` / `assembleDebug`, `releaseE2eSmokeTest` ×2.
