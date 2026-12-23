# telegram-automation

## Purpose

Telegram messaging / VoIP and accessibility click reliability used by Telegram UI automation.

## Requirements

### Requirement: Distinguish Message And Call Tools
The system SHALL route text messages to `send_telegram_message` and Telegram VoIP calls to `call_telegram`, never substituting one for the other.

#### Scenario: «позвони … через телеграм» uses call_telegram
- **WHEN** the user asks to call someone via Telegram
- **THEN** the agent uses `call_telegram` (not `send_telegram_message`)

### Requirement: Semantic Click Fallbacks
`ui_action` click / Telegram list taps SHALL try `ACTION_CLICK`, then clickable parents (skipping overly broad list/scroll containers), then a short `dispatchGesture` center tap when bounds are valid.

#### Scenario: Parent walk stops at RecyclerView
- **WHEN** walking parents after a failed click
- **THEN** traversal stops at broad targets such as `RecyclerView` / `ListView` / `ScrollView`

#### Scenario: Valid bounds enable gesture tap
- **WHEN** `ACTION_CLICK` and parent clicks fail but on-screen bounds have positive area
- **THEN** a gesture tap at the bounds center is eligible (`canPerformGestures` enabled in a11y config)

### Requirement: Chat And Text Arguments
For `send_telegram_message`, `chat` SHALL be the contact/chat search target and `text` SHALL be the message body; confirmation copy SHALL be human-readable without raw JSON.

#### Scenario: Confirmation names chat not JSON
- **WHEN** `send_telegram_message` awaits confirmation
- **THEN** the spoken/visible confirmation identifies the chat target and message body without dumping raw JSON arguments

### Requirement: Reliable Send After Set Text
After `ACTION_SET_TEXT` fills the Telegram composer, the system SHALL poll for Send for about 1.2–1.5s (≈150–200 ms steps). Discovery SHALL prefer label/`viewId` (`отправить`/`send`), then a geometric fallback to the clickable node right of the message `EditText` on the same row. Click SHALL use the semantic chain (`ACTION_CLICK` → parent → `dispatchGesture`). Diagnostics SHALL log match method or a short row dump on miss.

#### Scenario: Send appears after mic→plane animation
- **WHEN** `ACTION_SET_TEXT` fills the composer and the Send button (`contentDescription` «Отправить» / «Send») appears within the poll window
- **THEN** the adapter finds that node and performs a semantic click (not giving up after a single early snapshot)

#### Scenario: Geometric fallback beside EditText
- **WHEN** no node matches Send labels/`viewId` but a non-empty message `EditText` exists and a clickable/icon node sits to its right on the same row
- **THEN** that node is selected as Send (`method=bounds`) and clicked via the semantic click chain

#### Scenario: Miss logs composer-row candidates
- **WHEN** polling expires without a Send match
- **THEN** diagnostics include a few composer-row nodes (`cls`, `desc`, `clickable`, `bounds`) and the tool result does not claim the message was sent

### Requirement: Read App Window Under Overlay
Telegram UI discovery (`liveNodes` / chat list / composer) SHALL use the same non-Vox preferred application window as semantic clicks, not raw `rootInActiveWindow` when that root is the Vox overlay. After opening a chat via list tap or gesture, the system SHALL wait for screen settle before looking for the message field.

#### Scenario: Saved Messages under overlay
- **WHEN** `send_telegram_message` runs while the assistant overlay package would be the active window
- **THEN** chat/search/composer lookup uses a non-`ru.vox.assistant` application window root when available

#### Scenario: Settle after chat tap
- **WHEN** a chat row tap succeeds from the visible list
- **THEN** the adapter delays before resolving the message composer field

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

### Requirement: Gesture Tap After Failed ACTION_CLICK
UI clicks SHALL rematch via spoken-label semantics (and bounds when needed). After `ACTION_CLICK` fails on the node and eligible parents, the system SHALL `dispatchGesture` center-tap valid bounds, await the callback, and log `click ACTION_CLICK=false → gesture tap (x,y) → <result>`. Valid distilled bounds SHALL be tapped even when rematch misses.

#### Scenario: ContentDescription-only Send rematches and taps
- **WHEN** the Send control is found by bounds/`contentDescription` (e.g. «Записать голосовое сообщение») and live rematch by raw `text` would miss
- **THEN** rematch succeeds via spoken-label or bounds, and after `ACTION_CLICK=false` a gesture center tap is attempted

#### Scenario: Bounds-only fallback when rematch misses
- **WHEN** the distilled Send node has valid screen bounds but the live tree rematch returns null
- **THEN** a gesture tap at the distilled bounds center is attempted before reporting click failure

### Requirement: Send Click Verifies Composer Cleared
After a semantic/gesture click on Telegram Send, the adapter SHALL wait about 350–500 ms and check whether the message `EditText` still contains the outgoing text. If the text remains, the adapter SHALL perform exactly one additional direct `dispatchGesture` tap at the Send button center and re-check; only then may it report success or an honest failure (without claiming «Сообщение отправлено»).

#### Scenario: Stuck composer gets one gesture retry
- **WHEN** the first Send click leaves the message text in the composer
- **THEN** one gesture retry at the Send center is performed and the result reflects whether the field cleared
