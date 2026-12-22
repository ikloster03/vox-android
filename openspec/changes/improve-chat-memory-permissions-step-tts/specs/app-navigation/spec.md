## ADDED Requirements

### Requirement: Four root tabs including Memory
The floating bottom pill SHALL expose exactly four root tabs — Chat, Plan, Memory, Settings — using `MaterialTheme.colorScheme`, stadium clip-before-clickable, ~58–62.dp height, ≥48.dp touch targets, and IME hide behavior. Nested Settings destinations MUST continue to hide the pill.

#### Scenario: Memory tab is reachable
- **WHEN** the user selects the Memory tab
- **THEN** the Memory screen opens, the tab is selected, and TalkBack announces «Память»

#### Scenario: Nested screens still hide the pill
- **WHEN** the user is on Permissions, Models, LLM, or Test
- **THEN** the floating pill remains hidden whether or not the IME is visible

### Requirement: Permissions cards with status pills
Each permission SHALL be its own clear card/block with a high-contrast status pill (connected/enabled with check vs required/warning). Status text MUST NOT duplicate «Готово — Готово».

#### Scenario: Connected vs required is glanceable
- **WHEN** microphone is granted and contacts are denied
- **THEN** microphone shows a connected pill and contacts shows a required/warning pill without duplicated status wording

### Requirement: Permissions summary and bottom clearance
The Permissions screen top SHALL show a compact connected/required summary plus the TalkBack coexistence note. Action buttons SHALL be primary when not connected and tonal/outlined when connected. The Android 13+ / HyperOS restricted-settings hint MUST live only inside the accessibility-service card. Scroll content MUST clear the system gesture bar via bottom padding / `navigationBarsPadding()`.

#### Scenario: Bottom card clears gesture bar
- **WHEN** the user scrolls to the last permission card
- **THEN** the card remains fully above the system navigation/gesture inset

#### Scenario: Summary reflects counts
- **WHEN** three of five tracked permissions are connected
- **THEN** the summary announces connected and required counts for TalkBack
