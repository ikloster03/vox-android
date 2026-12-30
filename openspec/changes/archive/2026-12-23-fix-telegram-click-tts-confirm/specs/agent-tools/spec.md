## REMOVED Requirements

### Requirement: Sensitive Tools Require Confirmation
Sensitive tools such as `send_telegram_message` SHALL enter a pending confirmation state and SHALL execute only after an explicit confirm utterance/action.

#### Scenario: Telegram send awaits then executes
- **WHEN** the LLM calls `send_telegram_message`
- **THEN** the turn awaits confirmation, and only after «подтверждаю» (or equivalent) the send tool runs

#### Scenario: Incomplete send is honest
- **WHEN** confirmation is given but the tool reports Telegram was only opened / send not confirmed
- **THEN** the assistant reply does not prefix a false «Готово:» / «Сообщение отправлено»

## ADDED Requirements

### Requirement: Destructive Tools Require Confirmation
Destructive tools that delete user data (e.g. `forget_fact`) SHALL enter a pending confirmation state and SHALL execute only after an explicit confirm utterance/action. Incomplete or failed Telegram sends SHALL remain honest (no false «Готово:» / «Сообщение отправлено»).

#### Scenario: forget_fact awaits confirmation
- **WHEN** the LLM calls `forget_fact`
- **THEN** the turn awaits confirmation, and only after «подтверждаю» (or equivalent) the delete runs

#### Scenario: Incomplete send is honest
- **WHEN** `send_telegram_message` reports Telegram was only opened / send not confirmed
- **THEN** the assistant reply does not prefix a false «Готово:» / «Сообщение отправлено»

### Requirement: Explicit Telegram Send Without Confirmation
`send_telegram_message` SHALL be SAFE and execute immediately when the agent calls it. The confirmation gate MUST NOT block an explicit Telegram send. When the user asks to send a message without naming a channel (Telegram / SMS / email), the agent SHALL ask which channel to use instead of silently guessing.

#### Scenario: Explicit Telegram send runs without confirmation
- **WHEN** the user says «отправь маме в Telegram …» and the LLM calls `send_telegram_message`
- **THEN** the tool runs in the same turn and `awaitingConfirmation` is false

#### Scenario: Unspecified channel asks before tooling
- **WHEN** the user says «отправь маме сообщение …» without naming Telegram / SMS / email
- **THEN** the system prompt directs the model to briefly ask which channel to use rather than calling a send tool silently

### Requirement: User-Facing Speech Omits Screen Failure Dumps
Structured `ScreenFailureContext` blocks SHALL be available to the LLM / logs for the next ReAct step, but SHALL NEVER be spoken via TTS as the primary user-facing utterance. The TTS / overlay reply SHALL use a short human phrase. The system prompt SHALL instruct the model to speak screen nodes only when the user explicitly asked to read the screen.

#### Scenario: Exhausted recovery is sanitized for TTS
- **WHEN** a tool error contains `Контекст экрана: pkg=…; узлы=[…]`
- **THEN** the spoken text for the user does not include `pkg=`, `узлы=[`, or `recovery=[`
