## MODIFIED Requirements

### Requirement: Send Click Verifies Composer Cleared
After clicking Telegram Send, the adapter SHALL wait ~350–500 ms and verify the chat goal state before any Back press or Send retry. On confirmed success it SHALL return success immediately with no Back and no Send retry. On a genuine accidental attach sheet it MAY dismiss via Back and retry Send once only while still in the chat with a stuck composer. It MUST NEVER claim fake «Отправил» / «Сообщение отправлено».

#### Scenario: Stuck composer gets one gesture retry
- **WHEN** the first Send click leaves the message text in the composer and no real attach sheet is open
- **THEN** one Send retry at a freshly resolved Send control is performed and the result reflects whether the field cleared / message appeared in chat

#### Scenario: Accidental attach sheet is not reported as sent
- **WHEN** a click opens a real Attach / media menu (multiple sheet-only items) instead of sending
- **THEN** the tool does not report success; it dismisses via Back and retries Send once only if still in the chat with composer stuck; otherwise returns an honest not-sent error

## ADDED Requirements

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
