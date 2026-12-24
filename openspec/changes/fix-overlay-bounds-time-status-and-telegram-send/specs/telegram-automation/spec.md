## MODIFIED Requirements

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

### Requirement: Send Click Verifies Composer Cleared
After clicking Telegram Send, the adapter SHALL wait ~350–500 ms and confirm the composer no longer holds the outgoing text and that an Attach/media sheet did not open. On failure it SHALL dismiss the sheet if needed, retry Send once, then report an honest not-sent error — never «Отправил» / «Сообщение отправлено».

#### Scenario: Stuck composer gets one gesture retry
- **WHEN** the first Send click leaves the message text in the composer
- **THEN** one gesture retry at the Send center is performed and the result reflects whether the field cleared

#### Scenario: Accidental attach sheet is not reported as sent
- **WHEN** a click opens the Attach / media menu instead of sending
- **THEN** the tool does not report success; it dismisses/retries once when possible and otherwise returns an honest not-sent error
