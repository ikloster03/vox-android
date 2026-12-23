## ADDED Requirements

### Requirement: Vox-themed floating pill chrome
The floating bottom pill SHALL take surface, border, and tab colors exclusively from `MaterialTheme.colorScheme` (e.g. `surfaceContainerHigh` / `surfaceVariant` / `surface`, `outlineVariant`, active `primary`, inactive `onSurfaceVariant`). Hard-coded Telegram blues (`#1E2C3A`, `#4EA4F6`) MUST NOT be used.

#### Scenario: Selected tab uses Vox primary
- **WHEN** the Chat tab is selected
- **THEN** Chat uses a `primary`-tinted rounded full-tab surface and `primary` icon/label; Settings appears unselected with `onSurfaceVariant`

### Requirement: Rounded full-tab selection and ripple
Each bottom tab SHALL apply `clip` to a stadium / 50%-rounded shape **before** `clickable` / `selectable`, so press ripple stays inside the rounded tab. The selected fill SHALL wrap icon and label together with a small inner padding (~4.dp), not only the icon.

#### Scenario: Press ripple stays inside rounded tab
- **WHEN** the user presses a bottom tab
- **THEN** the ripple is clipped to the rounded tab and does not draw a rectangle outside the pill

### Requirement: Compact nearly full-width pill proportions
The floating pill SHALL span nearly the full width (`fillMaxWidth` with ~16.dp horizontal inset), sit above navigation insets with a modest bottom inset (~8.dp), and keep a compact height (~58–62.dp) with icon ~22–24.dp, ~2.dp gap, and label ~11–12.sp (`maxLines = 1`). TalkBack semantics (`Role.Tab`, `selected`, `contentDescription`) and ≥48.dp touch targets MUST remain.

#### Scenario: Compact full-bleed proportions
- **WHEN** the user views Chat or Settings with the IME closed
- **THEN** the pill is nearly full-width, about 58–62.dp tall, and content clears it via bottom content padding

### Requirement: Hide floating pill while IME is visible
When the soft keyboard is visible on Chat or Settings, the floating pill SHALL hide and `VoxBottomBarContentGap` SHALL be cleared so Chat input and Send/Voice sit above the keyboard. `MainActivity` MUST use `adjustResize`. Root content SHALL apply IME padding without double-counting navigation-bar insets on the pill. When the IME closes, the pill SHALL return.

#### Scenario: Chat input clears the keyboard
- **WHEN** the user focuses the Chat message field and the IME opens
- **THEN** the floating pill is hidden and Chat input plus Send/Voice remain fully visible above the keyboard

#### Scenario: Pill returns after IME closes
- **WHEN** the IME closes on Chat or Settings hub
- **THEN** the floating pill is shown again and content clears it via bottom content padding

#### Scenario: Nested screens still hide the pill
- **WHEN** the user is on Permissions, Models, LLM, or Test
- **THEN** the floating pill remains hidden whether or not the IME is visible
