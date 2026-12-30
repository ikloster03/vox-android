## ADDED Requirements

### Requirement: Reliable Send After Set Text
After inserting the message body into the Telegram composer via `ACTION_SET_TEXT`, the system SHALL poll for the Send control for up to about 1.2–1.5 seconds (≈150–200 ms steps) before failing. Discovery SHALL prefer label/`viewId` matches (`отправить`, `send`, including «отправить сообщение» / «send message»), then a geometric fallback: the nearest clickable (or icon-like) node on the same horizontal row as a non-empty message `EditText`, with `left >= editText.right` (small overlap tolerance) in the right part of the composer row. The click SHALL use the same semantic chain as other UI taps (`ACTION_CLICK` → clickable parent → `dispatchGesture` center tap). Diagnostics SHALL log match method (`desc` / `viewId` / `bounds`) or a short row dump when Send is missing.

#### Scenario: Send appears after mic→plane animation
- **WHEN** `ACTION_SET_TEXT` fills the composer and the Send button (`contentDescription` «Отправить» / «Send») appears within the poll window
- **THEN** the adapter finds that node and performs a semantic click (not giving up after a single early snapshot)

#### Scenario: Geometric fallback beside EditText
- **WHEN** no node matches Send labels/`viewId` but a non-empty message `EditText` exists and a clickable/icon node sits to its right on the same row
- **THEN** that node is selected as Send (`method=bounds`) and clicked via the semantic click chain

#### Scenario: Miss logs composer-row candidates
- **WHEN** polling expires without a Send match
- **THEN** diagnostics include a few composer-row nodes (`cls`, `desc`, `clickable`, `bounds`) and the tool result does not claim the message was sent
