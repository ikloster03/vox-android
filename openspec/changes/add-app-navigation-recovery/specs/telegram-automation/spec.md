## ADDED Requirements

### Requirement: Target Chat Context Inspection
Before opening search or re-tapping a chat row, `send_telegram_message` SHALL detect when the current Telegram screen is already the target chat: a non-editable title/header matching the chat query (including «Избранное» / «Saved Messages» aliases) AND a visible message composer (`EditText` that looks like a message field, not search). In that case the adapter SHALL type and send without navigating away.

#### Scenario: Already in Saved Messages
- **WHEN** `send_telegram_message` runs with chat «Избранное» and the distilled tree shows title «Избранное» (or Saved Messages alias) plus a message `EditText`
- **THEN** the adapter skips search/list navigation and proceeds to set text + Send

#### Scenario: Wrong chat is open
- **WHEN** another chat title is visible (not matching the target queries)
- **THEN** context inspection does not treat the screen as the target chat

### Requirement: Back Unwind Navigation Recovery
When Telegram UI automation cannot find the expected screen or control, the system SHALL attempt Back unwind via `AppNavigationRecovery`: up to 3× `GLOBAL_ACTION_BACK` with ~350–450 ms settle and a recheck after each press. Steps SHALL be logged at info level with tag `Recovery`.

#### Scenario: Modal closed by Back
- **WHEN** the first attempt fails because a modal/dialog blocks search/chat discovery
- **THEN** Back unwind recovers a navigable screen within ≤3 presses and the send path continues

### Requirement: Clean Relaunch Navigation Recovery
If Back unwind does not recover a navigable Telegram screen (or the foreground package left Telegram), the system SHALL perform a clean relaunch: `GLOBAL_ACTION_HOME`, then launch Telegram with `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TOP | FLAG_ACTIVITY_RESET_TASK_IF_NEEDED`, wait for settle, and perform exactly one full retry of the send attempt with no further relaunch loops. Steps SHALL be logged at info level with tag `Recovery`.

#### Scenario: Clean relaunch once
- **WHEN** Back unwind does not recover a navigable Telegram screen
- **THEN** the adapter performs one clean relaunch and exactly one retry; it does not relaunch again on the retry failure

### Requirement: Structured Screen Context On Exhaustion
If recovery levels are exhausted and the action still fails, the tool result SHALL include structured screen context: package name (when known), a short list of visible key node labels/buttons, the recovery steps attempted, and an honest note that send was not confirmed — never a fake «Сообщение отправлено».

#### Scenario: Exhausted recovery returns context
- **WHEN** Back unwind and the single clean relaunch retry both fail
- **THEN** the error output names `pkg`, lists key visible nodes, and lists recovery steps tried
