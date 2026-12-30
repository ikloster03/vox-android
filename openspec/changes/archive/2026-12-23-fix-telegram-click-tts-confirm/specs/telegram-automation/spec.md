## ADDED Requirements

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
