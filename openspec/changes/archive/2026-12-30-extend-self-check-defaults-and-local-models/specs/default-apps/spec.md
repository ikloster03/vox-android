## ADDED Requirements

### Requirement: Self-Check can evaluate default-app assignment readiness
`DefaultAppsStore` resolution (including soft defaults and installed-package checks) SHALL be usable by Self-Check to compute assigned / missing / uninstalled category id lists without exposing app labels or other PII in Self-Check notes.

#### Scenario: Uninstalled package treated as gap
- **WHEN** a stored messenger package is no longer installed
- **THEN** Self-Check lists `messenger` under `uninstalled` (and not as a successful assignment)
