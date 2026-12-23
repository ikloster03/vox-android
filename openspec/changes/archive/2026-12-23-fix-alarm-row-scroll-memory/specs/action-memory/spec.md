## ADDED Requirements

### Requirement: Time Slots Are Not Recipients
`ActionSlotParameterizer` MUST treat clock times `HH:MM` (e.g. `16:30`) as slot `{time}`. Digits, times, and short duration phrases MUST NEVER be classified as `{recipient}`. Building an intent key from `поставь будильник на 16:30` MUST NOT produce `поставь будильник на {recipient}:30`.

#### Scenario: Alarm request keeps time slot
- **WHEN** slot detection/buildIntentKey runs for user query `поставь будильник на 16:30` with a numeric/time fragment from UI args
- **THEN** the intent key contains `{time}` covering `16:30` and does not contain `{recipient}:30`
