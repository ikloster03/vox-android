## ADDED Requirements

### Requirement: Telegram-style Settings hub cards
The Settings hub SHALL use a clean «Настройки» title, then grouped cards with ~18–20.dp corners, screen insets, and gaps between groups. Surfaces MUST use Vox elevated tokens only. Each row SHALL show a tonal icon badge, title, subtitle, and clipped rounded ripple. Dividers MUST inset to the text start and MUST NOT follow the last row. Scroll content MUST clear the floating bottom pill.

#### Scenario: Hub lists four destinations in rounded cards
- **WHEN** the user opens Settings
- **THEN** Permissions, Models, LLM, and Test appear as title+subtitle rows with icon badges inside rounded elevated cards

#### Scenario: TalkBack merges settings row text
- **WHEN** TalkBack focuses a Settings hub row
- **THEN** title and subtitle are announced together as one actionable item

### Requirement: Nested settings share the same visual language
Permissions, Models, LLM, and Test SHALL keep Back to the Settings hub and present content in the same grouped rounded-card language. Existing controls and behavior MUST remain without functional regression.

#### Scenario: Nested screen keeps Back and logic
- **WHEN** the user opens Permissions (or Models / LLM / Test) from Settings
- **THEN** a Back action returns to the Settings hub and all prior controls on that screen remain usable inside the updated card chrome
