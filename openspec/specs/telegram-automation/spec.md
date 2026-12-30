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
After `ACTION_SET_TEXT` fills the Telegram composer, the system SHALL poll for Send for about 1.5–2.0s (≈150–200 ms steps). Discovery SHALL prefer «Отправить» / «Send» label/`viewId` and MUST ignore Attach / media / mic / voice / emoji controls. Geometric fallback SHALL use the rightmost eligible composer-row node after exclusions. Misses MUST log row diagnostics and MUST NOT claim the message was sent.

#### Scenario: Send appears after mic→plane animation
- **WHEN** `ACTION_SET_TEXT` fills the composer and the Send button (`contentDescription` «Отправить» / «Send») appears within the poll window
- **THEN** the adapter finds that node and performs a semantic click (not giving up after a single early snapshot)

#### Scenario: Attach / voice / emoji are never chosen as Send
- **WHEN** the composer row shows Attach / mic / emoji (and optionally Send)
- **THEN** discovery does not click Attach / mic / emoji; only a real Send match (or rightmost non-excluded fallback) is used

#### Scenario: Geometric fallback beside EditText
- **WHEN** no node matches Send labels/`viewId` but a non-empty message `EditText` exists and a clickable/icon node sits to its right on the same row after exclusions
- **THEN** the rightmost eligible node is selected as Send (`method=bounds`) and clicked via the semantic click chain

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
After clicking Telegram Send, the adapter SHALL wait ~350–500 ms and verify the chat goal state before any Back press or Send retry. On confirmed success it SHALL return success immediately with no Back and no Send retry. On a genuine accidental attach sheet it MAY dismiss via Back and retry Send once only while still in the chat with a stuck composer. It MUST NEVER claim fake «Отправил» / «Сообщение отправлено».

#### Scenario: Stuck composer gets one gesture retry
- **WHEN** the first Send click leaves the message text in the composer and no real attach sheet is open
- **THEN** one Send retry at a freshly resolved Send control is performed and the result reflects whether the field cleared / message appeared in chat

#### Scenario: Accidental attach sheet is not reported as sent
- **WHEN** a click opens a real Attach / media menu (multiple sheet-only items) instead of sending
- **THEN** the tool does not report success; it dismisses via Back and retries Send once only if still in the chat with composer stuck; otherwise returns an honest not-sent error

### Requirement: Positive Chat Transcript Goal Verification
Post-send verification SHALL count outgoing-text occurrences before/after Send and correlate the latest match with `sendStartedAt` via `GoalTimestampVerifier`. Success REQUIRES a cleared composer plus a non-stale count increase or a task-window timestamp match.

#### Scenario: Post-send success with message visible (Vox 0.23.0 regression)
- **WHEN** Send succeeds, the composer clears, and the outgoing text is visible in the chat transcript on a normal empty-composer chat screen
- **THEN** the tool returns success immediately with zero Back presses and zero Send retries

#### Scenario: Message count increments even if text already existed
- **WHEN** the outgoing text already appeared earlier in the same chat and the latest match is not timestamp-stale
- **THEN** success still requires `afterCount > beforeCount` together with a cleared composer

#### Scenario: Virtualized list with fresh HH:mm
- **WHEN** `afterCount == beforeCount` because an older duplicate scrolled off, the on-screen match shows `HH:mm` inside the task window, and the composer is empty
- **THEN** send is verified successful

#### Scenario: Stale yesterday or earlier-hour match rejected
- **WHEN** the only matching bubble carries «Вчера» / an `HH:mm` two hours before `taskStartedAt`
- **THEN** that match is not treated as fresh proof of sending

### Requirement: Strict Attach Sheet Detection
A lone composer paperclip control SHALL NOT count as an open attach sheet. A real attach bottom sheet REQUIRES at least two distinct sheet-only action items, excluding the composer's own paperclip.

#### Scenario: Post-send paperclip is not an attach sheet
- **WHEN** the normal empty-composer paperclip («Прикрепить медиа») is restored after a successful send and fewer than two sheet-only items are present
- **THEN** `attachOpen` is false

#### Scenario: Genuine multi-item attach sheet
- **WHEN** the tree shows multiple sheet-only items such as «Галерея», «Файл», and «Геопозиция»
- **THEN** `attachOpen` is true

### Requirement: No Stale Send Retry Outside Chat
The adapter MUST NOT click stale distilled Send bounds when Send rematch fails or the screen is the Telegram chat list. Back SHALL dismiss only a genuine attach sheet when send is not already confirmed. Unproven empty-composer post-click states MUST NOT instruct a blind `send_telegram_message` repeat.

#### Scenario: Never tap stale Send bounds on chat list
- **WHEN** after a Back or failed verify the distilled tree is the Telegram chat list and `findSendButton` returns null
- **THEN** the adapter does not gesture-tap stale Send coordinates and does not claim the message was sent

#### Scenario: Uncertain empty-composer state avoids blind resend
- **WHEN** Send was clicked and the composer no longer holds the outgoing text but transcript evidence is incomplete
- **THEN** the tool does not tell the model to blindly call `send_telegram_message` again

### Requirement: Telegram recipient verification

Vox SHALL require unique recipient evidence in the active Telegram window before entering text and before every send attempt.

#### Scenario: Two chats match «Мама» or that name appears only in a bubble
- **WHEN** two chats match «Мама» or that name appears only in a bubble
- **THEN** Vox requests clarification without writing a draft or pressing Send

#### Scenario: A different chat becomes active after text entry but before Send
- **WHEN** a different chat becomes active after text entry but before Send
- **THEN** Vox aborts without sending or retrying there and reports the unverified result

#### Scenario: An unrelated chat is visible without an intended recipient
- **WHEN** a Telegram composer or Send control is targeted with no nonblank recipient from the current request
- **THEN** Vox refuses the action and asks for the intended chat even if a single header is visible
- **AND** neither a saved recipe nor a prior turn supplies authorization

#### Scenario: Send appears after the active chat changes
- **WHEN** a different chat becomes visible while polling on the first attempt or retry
- **THEN** Vox rejects the new control without tapping cached bounds or initiating another recovery

#### Scenario: Non-message input
- **WHEN** a user searches in an identified Telegram search field or types in another application
- **THEN** the Telegram recipient rule does not require an open recipient for that input
