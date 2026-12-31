## MODIFIED Requirements

### Requirement: Telegram-style floating pill chrome
The floating pill SHALL use a moving mint selection and translucent border in both palettes, clear system insets and leave root content reachable.

#### Scenario: Change tab
- **WHEN** a root tab is selected
- **THEN** the highlight follows it and the selected tab remains announced

## ADDED Requirements

### Requirement: Appearance preference
Vox SHALL follow the system by default and remember an explicit light or dark choice.

#### Scenario: Restart
- **WHEN** the user chooses light on a dark device and restarts
- **THEN** the main UI retains light colors and dark system icons
