## MODIFIED Requirements

### Requirement: Default apps in agent system context
The agent system prompt SHALL include current Vox default apps with labels and `packageName` when any are set, including the nine extended categories (local/streaming music and video, SMS, audiobooks, health, blood glucose, weather).

#### Scenario: Prompt lists defaults
- **WHEN** messenger default is Telegram (`org.telegram.messenger`)
- **THEN** the system prompt contains a block naming that messenger default with package

#### Scenario: Prompt lists blood glucose default
- **WHEN** blood glucose default is set to an Ottai package
- **THEN** the system prompt block includes that category label and package

### Requirement: Use Vox default without re-asking
When a category default is set and the user does not name another app or channel, the agent SHALL use that default immediately and MUST NOT ask which app or channel to use.

#### Scenario: Messenger default without naming channel
- **WHEN** messenger default is Telegram and the user says «отправь сообщение жене Доброе утро»
- **THEN** the agent uses Telegram without asking «Через что отправить…»

#### Scenario: SMS default for send SMS
- **WHEN** SMS default is set and the user says «отправь СМС маме…» without naming another app
- **THEN** the agent uses that SMS `packageName` (for example via `open_app`) without asking which SMS app to use

#### Scenario: Notes default package
- **WHEN** notes default is a specific package and the user asks to create a note without naming an app
- **THEN** note creation prefers that `packageName`

#### Scenario: Clocks default for alarm or timer
- **WHEN** time/clocks default is set and the user asks to set an alarm or timer without naming an app
- **THEN** the agent uses that clock `packageName` (for example via `open_app`) without asking which clock app to use

#### Scenario: Local vs streaming media
- **WHEN** the user asks to play a local music/video file and the matching local category default is set
- **THEN** the agent opens the local music/video default; when the user asks for online/streaming music or video, the agent uses the streaming defaults instead

#### Scenario: Audiobooks default
- **WHEN** audiobooks default is set and the user says «включи аудиокнигу» without naming an app
- **THEN** the agent opens that audiobooks `packageName`

#### Scenario: Blood glucose via open_app and read_screen
- **WHEN** blood glucose default is set and the user asks about sugar/glucose
- **THEN** the agent opens that app and reads the screen (`open_app` + `read_screen`) instead of guessing a value

#### Scenario: Health metrics via open_app and read_screen
- **WHEN** health default is set and the user asks about steps, pulse, or sleep
- **THEN** the agent opens that health app and reads the screen

#### Scenario: Weather app vs get_weather tool
- **WHEN** the user asks «какая погода» / weather facts without asking to open an app
- **THEN** the agent still uses `get_weather`; when the user asks to open or look in the weather app and a weather default is set, the agent uses that weather `packageName` via `open_app`

### Requirement: Explicit app overrides Vox default
When the user explicitly names an app or channel, that request SHALL always override the Vox default for the turn.

#### Scenario: Explicit WhatsApp overrides Telegram default
- **WHEN** messenger default is Telegram and the user says «отправь через WhatsApp…»
- **THEN** the agent follows WhatsApp and does not force the Telegram default

### Requirement: Unset default keeps clarification
When no default is set for the relevant category, existing clarify-on-ambiguity behavior SHALL remain.

#### Scenario: No default keeps clarification
- **WHEN** no messenger, SMS, or mail default is set and the user says «отправь маме сообщение…» without a channel
- **THEN** the agent asks which channel to use instead of guessing
