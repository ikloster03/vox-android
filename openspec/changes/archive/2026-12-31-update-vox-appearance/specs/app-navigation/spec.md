## MODIFIED Requirements

### Requirement: Telegram-style floating pill chrome
The floating pill SHALL sit above system navigation insets with a soft shadow and
translucent border, use a moving mint/primary selection highlight that follows the
selected root tab in both appearance palettes, and leave root content reachable.
Screen content on root tabs MUST NOT be obscured by the pill.

#### Scenario: Selected tab accent
- **WHEN** the Chat tab is selected
- **THEN** Chat shows the selected surface tint and accent color, and Settings appears unselected (and vice versa when Settings is selected)

#### Scenario: Content clears the pill
- **WHEN** the user scrolls or views content on Chat or Settings
- **THEN** interactive content remains reachable above the floating pill via bottom content padding

#### Scenario: Change tab
- **WHEN** a root tab is selected
- **THEN** the highlight follows it and the selected tab remains announced

## ADDED Requirements

### Requirement: Appearance preference
Vox SHALL follow the system by default and remember an explicit light or dark choice.

#### Scenario: Restart
- **WHEN** the user chooses light on a dark device and restarts
- **THEN** the main UI retains light colors and dark system icons
