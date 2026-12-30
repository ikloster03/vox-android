## ADDED Requirements

### Requirement: Row Context For Ambiguous List Controls
`read_screen` / `ScreenDistiller` JSON SHALL include an optional compact `"row"` string on ambiguous list controls (checkable widgets and clickable peers with empty, generic, or duplicated labels). `"row"` MUST come from neighboring nodes in the same horizontal band, exclude the control’s own text/desc, and stay within ~80–100 characters. Unique non-generic text controls MUST omit `"row"`.

#### Scenario: Alarm list switches share On/Off labels
- **WHEN** the clock alarms list shows switches labeled «Включено» next to distinct times `11:30` and `16:30`
- **THEN** each switch node in the distilled JSON has a distinct `"row"` containing its row’s time/label text (e.g. `11:30` vs `16:30`) and not the generic On/Off label alone

#### Scenario: Unique labeled button has no row
- **WHEN** a clickable button has a unique non-generic label (e.g. «Отправить») and no duplicate peers
- **THEN** the distilled node omits `"row"`
