## ADDED Requirements

### Requirement: Unexpected Window Recovery Guidance
The ReAct system prompt SHALL instruct the model: when a tool or `ui_action` reports an unexpected window, blocking dialog, or structured screen-context failure, first inspect with `read_screen`, try closing via `ui_action` `navigate_back` / click «Закрыть»/«Отмена»/«Назад», or relaunch with `open_app`, and only then tell the user about the failure.

#### Scenario: Prompt mentions navigate_back before user-facing error
- **WHEN** the orchestrator builds the system prompt
- **THEN** it contains guidance to use `read_screen`, `navigate_back` / dismiss, or `open_app` before reporting an unexpected-window failure to the user

### Requirement: ui_action Navigate Back
`ui_action` SHALL accept action `navigate_back` (alias `back`) and perform `GLOBAL_ACTION_BACK` through the accessibility service when available.

#### Scenario: navigate_back executes without confirmation
- **WHEN** the LLM calls `ui_action` with `action=navigate_back`
- **THEN** the tool runs immediately (SAFE) and attempts a global Back
