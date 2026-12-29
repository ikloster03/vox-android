## ADDED Requirements

### Requirement: Device ROM Profile Detection
The system SHALL detect a device/ROM profile at runtime from `Build.MANUFACTURER`,
`Build.BRAND`, `Build.MODEL`, the ROM name and version, and the `versionName` of
the clock app, the Recents host, and SystemUI.

#### Scenario: HyperOS version detected
- **WHEN** `ro.mi.os.version.incremental` is `OS3.0.303.0.WOCCNXM`
- **THEN** the detected profile is `HyperOS 3.0.303.0`

#### Scenario: Other skins detected
- **WHEN** One UI or ColorOS properties are present
- **THEN** the profile names that ROM family and version

### Requirement: Profile-Keyed Strategy Selection
OEM-specific scenario strategies SHALL be keyed by ROM profile and target app
version. The exact verified profile `HyperOS 3.0.303.0` SHALL use `oem_verified`,
the same HyperOS major or minor SHALL use `oem_compatible_untested`, and any
other skin SHALL use `generic`.

#### Scenario: Verified profile
- **WHEN** the profile is `HyperOS 3.0.303.0` and the target app is the verified package
- **THEN** the strategy tier is `oem_verified`

#### Scenario: Compatible HyperOS build
- **WHEN** the profile is another HyperOS 3.x build
- **THEN** the strategy tier is `oem_compatible_untested`

#### Scenario: Other skin
- **WHEN** the ROM is One UI, ColorOS, stock Android, or unknown
- **THEN** the strategy tier is `generic`

### Requirement: Separate OEM Strategy Classes
Clock, Recents, and media-control behavior SHALL live in separate per-OEM
strategy classes with generic counterparts. Safety rules SHALL apply to every
strategy, and the generic strategy SHALL abort on ambiguity.

#### Scenario: Generic ambiguity aborts
- **WHEN** the generic strategy finds more than one candidate for a destructive action
- **THEN** it performs no destructive action

#### Scenario: Agent fallback for generic read-only steps
- **WHEN** a read-only scenario fails under the generic strategy
- **THEN** it is retried once through the normal agent path and re-verified

### Requirement: Profile Fields In Scenario Reports
Every scenario result SHALL report `profile=<rom version>` and
`strategy=oem_verified|oem_compatible_untested|generic`. The batch header SHALL
include `device_profile=…` and `verified_profile=HyperOS 3.0.303.0`.

#### Scenario: Report carries profile
- **WHEN** a batch summary is formatted
- **THEN** the header shows both profile fields and each result shows `profile` and `strategy`

### Requirement: Calibration Flag On Non-Verified Failures
When a step fails under a non-verified profile, the result SHALL be `FAILED`
with `needs_calibration=true`, or `UNSUPPORTED` with reason `profile_unverified`
when no generic strategy exists.

#### Scenario: Failure on another skin
- **WHEN** a scenario step fails under `generic` or `oem_compatible_untested`
- **THEN** the result has `needs_calibration=true`

#### Scenario: Failure on the verified profile
- **WHEN** a scenario step fails under `oem_verified`
- **THEN** `needs_calibration` is not set

### Requirement: Xiaomi Selection-Mode Alarm Delete
On HyperOS Clock, alarm delete and cleanup SHALL long-press the card holding the
time and «Vox тест», verify that selection mode holds exactly that one card,
then press «Удалить», confirm if asked, and verify the card is gone.

#### Scenario: Wrong selection aborts
- **WHEN** selection mode checks another alarm or more than one item
- **THEN** the routine presses ✕ and fails without deleting

#### Scenario: Alarm card identification
- **WHEN** `alarm.edit` or `alarm.delete` looks for the test alarm
- **THEN** it matches the card by the «Vox тест» label plus time

### Requirement: Stale Test Alarm Cleanup
At clocks pack start the system SHALL remove stale alarms labelled «Vox тест»
left by previous runs, using the same delete routine.

#### Scenario: Stale alarm removed
- **WHEN** a previous run left a «Vox тест» alarm
- **THEN** it is removed before the pack runs and user alarms stay intact

### Requirement: Timer Running Verification
A timer SHALL count as running when the countdown changes between two snapshots,
pause/stop/reset controls are present, or the start button is gone.

#### Scenario: Unlabelled running timer
- **WHEN** the countdown text changes between two snapshots
- **THEN** the timer is verified as running

### Requirement: Mandatory Timer And Stopwatch Cleanup
After timer and stopwatch scenarios the system SHALL stop, reset, and remove any
state the run may have created, whatever the verifier reported. A skipped
dependent scenario MUST NOT skip that cleanup. A leftover timer SHALL make the
batch `COMPLETED_WITH_ERRORS`.

#### Scenario: Failed verifier still cleans up
- **WHEN** `timer.start` fails verification and `timer.stop` is skipped
- **THEN** cleanup still returns the timer to idle

### Requirement: Stopwatch Start Discovery
Stopwatch start SHALL be found by id or description, falling back to the largest
clickable round button in the lower half, and verified by changing digits. Node
candidates SHALL be logged without user text.

#### Scenario: Unlabelled round button
- **WHEN** the stopwatch start button has no text
- **THEN** the large round button in the lower half is pressed

### Requirement: Persistent World-City Leftovers
Test-created world cities SHALL be stored persistently and removed at pack start.
A city Vox did not create MUST NOT be deleted; the scenario SHALL choose another
test city instead.

#### Scenario: User-owned city is kept
- **WHEN** «Токио» exists and Vox did not record it
- **THEN** another city is used and «Токио» stays

#### Scenario: Recorded leftover removed
- **WHEN** a city recorded by Vox is still present at pack start
- **THEN** it is removed and verified gone before the test

### Requirement: HyperOS Recents Matching
HyperOS Recents matching SHALL use the app label, known aliases, and content
descriptions partially and case-insensitively, and SHALL scroll Recents to find
the card.

#### Scenario: Alias label finds Contacts
- **WHEN** Recents shows «Контакты» for `com.android.contacts`
- **THEN** that card is matched

### Requirement: Final Recents Sweep
After the batch the system SHALL dismiss Recents cards of every package tested
in the run and every app that came to the foreground during it, never touching
Vox or other apps, and SHALL report `apps_left_open=[…]`.

#### Scenario: Side-effect app closed
- **WHEN** Contacts came to the foreground during the run
- **THEN** the final sweep dismisses its card

### Requirement: VLC And Yandex Music Start
VLC SHALL start from Audio → Songs or Video and report `UNSUPPORTED` /
`no_local_media` for an empty library, skipping permission or onboarding screens
without granting permissions. Yandex Music SHALL start from «Моя волна», the
main play button, or a collection track.

#### Scenario: Empty VLC library
- **WHEN** the VLC library has no items
- **THEN** the status is `UNSUPPORTED` with `no_local_media`

### Requirement: HyperOS Control Center Media Controls
On HyperOS, media controls SHALL be searched in the notification shade and the
Control Center, pressed only when attributable to the target package by app
label or media title, and dismissed with BACK.

#### Scenario: Control Center media matched
- **WHEN** the target app's media player is shown in Control Center
- **THEN** its controls are exercised and Control Center is dismissed with BACK

#### Scenario: Unattributable controls
- **WHEN** Control Center controls cannot be attributed to the target package
- **THEN** the result is `UNSUPPORTED` and no control is pressed
