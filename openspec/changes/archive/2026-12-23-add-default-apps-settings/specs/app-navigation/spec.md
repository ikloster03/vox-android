## ADDED Requirements

### Requirement: Default apps settings navigation
The Settings hub SHALL include a compact destination «Приложения по умолчанию». Nested screens for the category list and per-category app picker SHALL use Back navigation, hide the floating bottom pill, keep touch targets ≥48.dp, and expose TalkBack semantics (`contentDescription`, `Role.Button`, selected state where applicable). Rows SHALL stay compact (≤2 lines) using shared compact list / settings chrome patterns and `MaterialTheme.colorScheme` only.

#### Scenario: Open default apps from Settings
- **WHEN** the user opens Settings and taps «Приложения по умолчанию»
- **THEN** the category list screen opens with Back to the Settings hub and the bottom pill is hidden

#### Scenario: Pick app for a category
- **WHEN** the user opens a category, searches, and taps an app (or «Не выбрано»)
- **THEN** the selection is saved immediately and navigation returns to the category list
