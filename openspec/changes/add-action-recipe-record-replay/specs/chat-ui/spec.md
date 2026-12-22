## ADDED Requirements

### Requirement: Action recipe stats and slots in Memory UI
«Память → Действия» list and detail SHALL show auto-run status (`Включено` / `Отключено` / `Отключено (ошибки)`), `successCount`/`failCount`, app version when known, slots, and human-readable steps with Vox compact styling and TalkBack targets ≥ `48.dp`.

#### Scenario: Detail shows stats and disabled-by-errors status
- **WHEN** the user opens a recipe auto-disabled after repeated replay failures
- **THEN** detail shows failure stats and «Отключено (ошибки)» while allowing manual re-enable
