## ADDED Requirements

### Requirement: Self-Check RU and EN strings
Self-Check UI strings (hub title/hint, Run, Stop, Share report, status labels, empty/idle hints, TalkBack descriptions) SHALL exist in English (`res/values/`) and Russian (`res/values-ru/`).

#### Scenario: Russian locale shows Режим проверки
- **WHEN** the effective language is RU
- **THEN** the Settings hub row title is «Режим проверки» and primary actions use Russian labels

#### Scenario: English locale shows Self-Check
- **WHEN** the effective language is EN
- **THEN** the Settings hub row title is «Self-Check» and primary actions use English labels
