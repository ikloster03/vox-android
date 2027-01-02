## ADDED Requirements

### Requirement: Toggle Step Labels Prefer Row Time
Action transparency step TTS and overlay labels for toggle / `set_toggle` steps
SHALL prefer a single phrase that includes the alarm row time (and enable/disable
intent) rather than generic control text («Включено», «Отключено», «Будильник»).

#### Scenario: Enable 13:30 label
- **WHEN** the agent runs `set_toggle` with desired ON on row `13:30`
- **THEN** the step label contains `13:30` and enable wording, identical for TTS
  and overlay
