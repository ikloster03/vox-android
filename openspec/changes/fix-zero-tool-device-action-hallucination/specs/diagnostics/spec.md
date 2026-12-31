## ADDED Requirements

### Requirement: Deduplicate Consecutive A11y Snapshot Logs
The accessibility snapshot logger SHALL suppress consecutive identical snapshot log lines that share the same `(packageName, windowCount, nodeCount, bytes)` signature. A suppressed repeat MAY be emitted at most once per 60 seconds with a repeat counter. When any of those values change, the new snapshot MUST be logged immediately.

#### Scenario: Lockscreen systemui spam
- **WHEN** the screen is off and distilled snapshots repeatedly report `pkg=com.android.systemui`, `nodes≈0`, unchanged windows/bytes every few seconds
- **THEN** the debug ring buffer does not fill with dozens of identical `D/A11y: snapshot …` lines; only the first (and at most a periodic summary) is kept until the signature changes

### Requirement: Tail-Preserving Diagnostics Log Export
Diagnostics text export SHALL prefer the **most recent** log entries when capping export size (approximately the latest 150 entries and/or ~10–12 KB of log lines). If older entries are omitted, the export MUST include a short header note that older lines were dropped so pasting into chat keeps the incident tail.

#### Scenario: Export keeps the incident
- **WHEN** the ring buffer holds 500 lines and the newest lines contain the failing agent turn
- **THEN** the shared/copied diagnostics report ends with those newest lines (not truncated mid-tail by chat paste limits caused by leading spam)
