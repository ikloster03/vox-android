## ADDED Requirements

### Requirement: open_url tool uses Vox browser default
The agent SHALL expose a SAFE `open_url` tool that opens an `http`/`https` URL via `Intent.ACTION_VIEW` (with `CATEGORY_BROWSABLE` when appropriate). When a Vox browser default package is set and still installed, the launcher SHALL set `intent.setPackage(defaultBrowserPkg)`; if that package cannot resolve the URL or is unset/uninstalled, the tool SHALL fall back to the system default handler without failing solely because the preferred package is missing.

#### Scenario: open_url targets configured Chrome
- **WHEN** browser default is `com.android.chrome` and the user asks to open `https://example.com`
- **THEN** the launched intent uses package `com.android.chrome` for that URL

#### Scenario: open_url falls back when preferred uninstalled
- **WHEN** browser default package is stored but not installed
- **THEN** `open_url` opens the URL with the system resolver (no forced package) instead of failing only for that reason

#### Scenario: open_url rejects blank url
- **WHEN** `open_url` is called without a usable URL
- **THEN** the tool returns an error and does not start an activity

## MODIFIED Requirements

### Requirement: Default apps in agent system context
The agent system prompt SHALL include current Vox default apps with labels and `packageName` when any are set, including browser and the extended categories (local/streaming music and video, SMS, audiobooks, health, blood glucose, weather).

#### Scenario: Prompt lists defaults
- **WHEN** messenger default is Telegram (`org.telegram.messenger`)
- **THEN** the system prompt contains a block naming that messenger default with package

#### Scenario: Prompt lists browser default
- **WHEN** browser default is set to Chrome
- **THEN** the system prompt block includes the browser category label and package

#### Scenario: Prompt lists blood glucose default
- **WHEN** blood glucose default is set to an Ottai package
- **THEN** the system prompt block includes that category label and package

### Requirement: Use Vox default without re-asking
When a category default is set and the user does not name another app or channel, the agent SHALL use that default immediately and MUST NOT ask which app or channel to use.

#### Scenario: Messenger default without naming channel
- **WHEN** messenger default is Telegram and the user says «отправь сообщение жене Доброе утро»
- **THEN** the agent uses Telegram without asking «Через что отправить…»

#### Scenario: Browser default for open site or search
- **WHEN** browser default is set and the user asks to open a site, search the web, or open the browser without naming an app
- **THEN** the agent uses `open_url` and/or that browser `packageName` without asking which browser to use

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

#### Scenario: Explicit Firefox overrides Chrome browser default
- **WHEN** browser default is Chrome and the user says «открой в Firefox…»
- **THEN** the agent follows Firefox and does not force the Chrome default
