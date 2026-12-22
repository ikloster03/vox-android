## ADDED Requirements

### Requirement: Nested Plan and Memory destinations
The app SHALL expose nested destinations under Plan and Memory: Plan completed list, Plan task create/edit, and Memory fact create/edit. These destinations MUST NOT appear as root bottom-bar tabs. The floating bottom pill MUST stay hidden on all nested Plan/Memory routes (same policy as nested Settings). System Back and toolbar Back MUST pop to the parent Plan or Memory root (or Completed when editing from there).

#### Scenario: Nested plan routes hide the pill
- **WHEN** the user is on Plan completed or a Plan task editor
- **THEN** the floating pill is hidden whether or not the IME is visible

#### Scenario: Nested memory routes hide the pill
- **WHEN** the user is on a Memory fact editor
- **THEN** the floating pill is hidden whether or not the IME is visible

#### Scenario: Root tabs unchanged
- **WHEN** the app starts on the main graph
- **THEN** root tabs remain exactly Chat, Plan, Memory, Settings
