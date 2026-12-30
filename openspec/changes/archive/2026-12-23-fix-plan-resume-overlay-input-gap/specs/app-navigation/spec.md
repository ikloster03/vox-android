## ADDED Requirements

### Requirement: Above-pill content gap
Root tab content bottom inset MUST reserve floating-pill height, outer bottom padding, system navigation-bar inset, and an explicit above-pill gap of about 10–12.dp while the pill is visible. When the IME is open the pill is hidden and content uses `imePadding()` without that pill reservation.

#### Scenario: Closed keyboard reserves pill plus gap
- **WHEN** a root tab is shown and the IME is closed
- **THEN** content bottom padding clears the pill, navigation bars, and leaves ~10–12.dp above the pill

#### Scenario: Open keyboard drops pill reservation
- **WHEN** the IME becomes visible on a root tab
- **THEN** the floating pill is hidden and content bottom padding no longer reserves the pill gap
