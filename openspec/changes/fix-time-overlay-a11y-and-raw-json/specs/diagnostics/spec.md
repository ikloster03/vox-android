## ADDED Requirements

### Requirement: Persist and export last crash
The app SHALL install a chained `UncaughtExceptionHandler` that writes the latest crash timestamp, thread name, exception message, and stacktrace to a small file under the app files directory (`last_crash.txt`). `=== Vox diagnostics ===` MUST include a `--- Last crash ---` section when a crash file exists. Export MUST NOT include secrets. Clearing/rotating the last-crash file after a successful export or explicit clear is allowed.

#### Scenario: Crash survives restart
- **WHEN** the process dies with an uncaught exception and the user later copies diagnostics
- **THEN** the report contains `--- Last crash ---` with the exception message/stack from the previous process

#### Scenario: Handler chains to the default
- **WHEN** the custom handler records a crash
- **THEN** it still invokes the previous/default `UncaughtExceptionHandler` so system crash reporting is not broken

### Requirement: Report Accessibility settings vs live bind state
Diagnostics SHALL report both whether Vox Accessibility is enabled in Android Settings and whether `VoxAccessibilityService` is currently bound (`service=active` vs `service=NOT_ACTIVE — rebound needed`).

#### Scenario: Settings on but service dead
- **WHEN** Accessibility is enabled in Settings but `VoxAccessibilityService.instance` is null
- **THEN** the diagnostics header shows Accessibility on with an explicit NOT_ACTIVE / rebound-needed marker
