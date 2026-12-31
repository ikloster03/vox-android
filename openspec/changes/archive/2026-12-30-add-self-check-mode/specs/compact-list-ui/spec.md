## ADDED Requirements

### Requirement: Self-Check progress uses compact rows
The Self-Check progress list SHALL use compact ≤2-line rows on `MaterialTheme.colorScheme` only: check name + status/duration on line 1, concise note on line 2 (ellipsis). Rows MUST expose TalkBack `contentDescription` with name, status, and note without reading full log dumps. Touch targets for Run/Stop/Share SHALL be ≥48.dp.

#### Scenario: Long note truncates
- **WHEN** a check note exceeds one line
- **THEN** the row still shows at most two text lines with ellipsis and does not expand for the full dump
