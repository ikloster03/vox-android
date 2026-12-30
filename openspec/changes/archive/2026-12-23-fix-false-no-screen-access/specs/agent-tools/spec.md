## ADDED Requirements

### Requirement: Screen Access Via Tools When Accessibility On
When Accessibility is enabled, the system prompt SHALL state that Vox can use `open_app`, `read_screen`, and `ui_action` for screen/app data. The agent MUST NOT claim missing screen/app access without attempting those tools.

#### Scenario: Timer remaining while Clock is backgrounded
- **WHEN** the user asks how much time is left on a timer and the active a11y tree is only a system island
- **THEN** the model is instructed to `open_app` the Clock default and `read_screen`, not to claim missing screen access

### Requirement: Open Default App For In-App Lookups
If the user asks for data inside an app (timer, alarm, messages, mail, notes, calendar, tasks) and that app is not visible in the current snapshot, the agent SHALL `open_app` using Vox default-apps guidance, then `read_screen`.

#### Scenario: Notes lookup when Notes is not foreground
- **WHEN** the user asks what is in a note and Notes is not the active window
- **THEN** the agent opens the notes default via `open_app` before answering from the screen

### Requirement: Single Retry On False Screen-Access Denial
If the first ReAct reply has empty tool calls, Accessibility is available, and the assistant text claims missing screen/app access, the orchestrator SHALL drop that reply, inject a system reminder to use `open_app` / `read_screen`, and retry once. A second empty-tools denial MUST be returned to the user (no loop).

#### Scenario: False denial nudges once
- **WHEN** the model answers «доступа к экрану … нет» with `tools=[]` on step 1 and Accessibility is on
- **THEN** the orchestrator retries once with a screen-access tool reminder and does not retry again if tools stay empty

### Requirement: Prefer Application Window Over Shallow System Island
When multiple a11y windows exist, window selection SHALL prefer a non-own `TYPE_APPLICATION` tree over a shallow HyperOS/system island (`miui.systemui.plugin`, accessibility overlay, thin `com.android.systemui`), so `read_screen` / clicks are not limited to ~3 island nodes.

#### Scenario: miui.systemui.plugin island under home or app
- **WHEN** windows include `miui.systemui.plugin` with few nodes and another application window with content
- **THEN** the preferred root is the application window, not the island
