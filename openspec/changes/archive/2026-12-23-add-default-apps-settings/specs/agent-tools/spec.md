## ADDED Requirements

### Requirement: Default apps in agent system context
The agent system prompt SHALL include current Vox default apps with labels and `packageName` when any are set.

#### Scenario: Prompt lists defaults
- **WHEN** messenger default is Telegram (`org.telegram.messenger`)
- **THEN** the system prompt contains a block naming that messenger default with package

### Requirement: Use Vox default without re-asking
When a category default is set and the user does not name another app or channel, the agent SHALL use that default immediately and MUST NOT ask which app or channel to use.

#### Scenario: Messenger default without naming channel
- **WHEN** messenger default is Telegram and the user says «отправь сообщение жене Доброе утро»
- **THEN** the agent uses Telegram without asking «Через что отправить…»

#### Scenario: Notes default package
- **WHEN** notes default is a specific package and the user asks to create a note without naming an app
- **THEN** note creation prefers that `packageName`

#### Scenario: Clocks default for alarm or timer
- **WHEN** time/clocks default is set and the user asks to set an alarm or timer without naming an app
- **THEN** the agent uses that clock `packageName` (for example via `open_app`) without asking which clock app to use

### Requirement: Explicit app overrides Vox default
When the user explicitly names an app or channel, that request SHALL always override the Vox default for the turn.

#### Scenario: Explicit WhatsApp overrides Telegram default
- **WHEN** messenger default is Telegram and the user says «отправь через WhatsApp…»
- **THEN** the agent follows WhatsApp and does not force the Telegram default

### Requirement: Unset default keeps clarification
When no default is set for the relevant category, existing clarify-on-ambiguity behavior SHALL remain.

#### Scenario: No default keeps clarification
- **WHEN** no messenger or mail default is set and the user says «отправь маме сообщение…» without a channel
- **THEN** the agent asks which channel to use instead of guessing
