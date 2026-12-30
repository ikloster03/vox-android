## ADDED Requirements

### Requirement: Known Packages Include Ottai Seas And Fitbit
`DefaultAppKnownPackages` / `InstalledAppsCatalog` recommended lists SHALL include `com.ottai.seas` under blood glucose and `com.fitbit.FitbitMobile` under health and fitness.

#### Scenario: Ottai Seas recommended for blood glucose
- **WHEN** `com.ottai.seas` is installed
- **THEN** it appears in recommended apps for the blood glucose category

#### Scenario: Fitbit recommended for health
- **WHEN** `com.fitbit.FitbitMobile` is installed
- **THEN** it appears in recommended apps for the health and fitness category
