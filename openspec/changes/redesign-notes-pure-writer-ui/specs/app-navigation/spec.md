## ADDED Requirements

### Requirement: Notes Pure Writer root keeps floating pill
The Notes root destination (`notes`) SHALL host the Pure Writer distraction-free editor as the primary surface while the four-tab floating bottom pill remains visible (Assistant · Tasks · Notes · Settings). Floating editor chrome (notebook pill and new-note `+`) SHALL clear the pill via above-pill padding and SHALL tuck or hide when the IME is open (same IME hide policy as other root tabs). Nested `vox_note/{noteId}` MAY remain for deep links; when used, it continues to hide the floating pill.

#### Scenario: Notes root shows four-tab pill
- **WHEN** the user is on the Notes root tab with the IME closed
- **THEN** the floating bottom pill is visible with exactly four tabs and the Pure Writer editor is shown

#### Scenario: Nested note route still hides pill
- **WHEN** navigation is on `vox_note/{noteId}`
- **THEN** the floating bottom pill is hidden
