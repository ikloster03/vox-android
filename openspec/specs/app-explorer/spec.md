# app-explorer Specification

## Purpose

Read-only App Explorer mode that maps app UI structure for agent navigation without destructive actions.

## Requirements

### Requirement: Persistent App UI Map
The system SHALL persist an `AppUiMap` per explored package with `packageName` (unique key), `appLabel`, `appVersionCode`, `appVersionName`, `exploredAtMs`, `status` (`COMPLETED` | `PARTIAL` | `FAILED`), `screens` (signature/title/activity, interactive elements, safe transitions), and a compact token-efficient `promptSummary`.

#### Scenario: Save and reload explored map
- **WHEN** exploration of an app completes successfully
- **THEN** the map is written to durable storage keyed by `packageName` and reloads with the same screens and `promptSummary`

#### Scenario: Re-run overwrites prior map
- **WHEN** the user re-runs exploration for the same package
- **THEN** the stored map is replaced (including version fields and screens)

### Requirement: Version Awareness And Invalidation
The system SHALL record `PackageInfo.longVersionCode` and `versionName` at exploration time. When the installed `longVersionCode` differs from `appVersionCode`, the map SHALL be treated as outdated: never injected into the agent prompt, surfaced in Settings as needing re-exploration («Приложение обновилось — нужно переисследовать»), and refreshable via a re-run action. Uninstalled packages SHALL NOT crash; the entry remains deletable.

#### Scenario: Updated app invalidates prompt injection
- **WHEN** the installed `versionCode` differs from the stored `appVersionCode`
- **THEN** the map is marked outdated and its `promptSummary` is not injected into the ReAct system prompt

#### Scenario: Matching version allows injection
- **WHEN** the installed `versionCode` equals the stored `appVersionCode` and status is usable
- **THEN** the compact `promptSummary` MAY be injected into the agent prompt for that package

### Requirement: Strictly Read-Only Exploration Guard
`ExplorerActionGuard` SHALL refuse editable, checkable, and password elements, denylisted sensitive packages (shared with Secure Vision), and mutating/destructive RU+EN keyword matches on text, contentDescription, or viewId. Safe navigation controls MAY be allowed.

#### Scenario: Mutating keyword is blocked
- **WHEN** an element label or view id contains a denylisted mutating keyword such as «отправить» or `delete`
- **THEN** the guard refuses the tap and exploration does not activate that element

#### Scenario: Checkable or editable is blocked
- **WHEN** an element is `isCheckable`, `isEditable`, or `isPassword`
- **THEN** the guard refuses the tap

#### Scenario: Sensitive package is refused
- **WHEN** the target package is on the banking/payment/password-manager/2FA/SystemUI denylist
- **THEN** exploration does not start for that package

#### Scenario: Safe navigation is allowed
- **WHEN** an element is a tab, menu, Back, or Settings-style navigation label without mutating keywords
- **THEN** the guard allows the tap

### Requirement: Bounded Cancellable Traversal
`AppExplorerEngine` SHALL explore with a bounded step budget (about 30 navigation steps) and time budget (about 60 seconds), discover tabs/bottom-nav/drawer/menu and read-only sub-screens, unwind with system Back, and if a tap leaves `targetPackage` immediately Back out and record an external exit so it is not tapped again. Exploration SHALL be cancellable at any time (Stop + user intervention). The engine SHALL NOT TTS-read all screen nodes.

#### Scenario: External package bounce
- **WHEN** a tap navigates outside the target package
- **THEN** the engine presses Back, records the element as an external exit, and does not tap it again

#### Scenario: Cancel stops promptly
- **WHEN** the user presses Stop during exploration
- **THEN** traversal stops without further taps and any transient overlay is hidden

### Requirement: Explorer Settings Surfaces
Settings SHALL expose «Исследователь приложений» with explored count and an outdated indicator when any map is stale. The list screen SHALL use compact ≤2-line rows (name + outdated; version/screens or update hint), per-row refresh and trash-with-confirm, row → detail (map, versions, re-run/delete), FAB → searchable launchable app picker (sensitive packages filtered or unavailable), and a live progress state with Stop.

#### Scenario: Delete requires confirmation
- **WHEN** the user taps the trash icon on an explored app
- **THEN** a confirmation dialog is shown before the map is deleted

#### Scenario: Picker blocks sensitive packages
- **WHEN** the app picker lists installed launchable apps
- **THEN** denylisted sensitive packages are unavailable for exploration
