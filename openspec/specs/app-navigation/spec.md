# app-navigation Specification

## Purpose

Root Chat/Settings navigation, floating pill chrome, and nested Settings hub destinations.

## Requirements

### Requirement: Two-tab root bottom navigation
The app SHALL expose exactly two root bottom-navigation destinations: **Chat** («Чат») and **Settings** («Настройки»).

#### Scenario: Root tabs are Chat and Settings only
- **WHEN** the user is on a root destination (Chat or Settings hub)
- **THEN** the floating bottom pill is visible and contains exactly two tabs labeled «Чат» and «Настройки»

### Requirement: Telegram-style floating pill chrome
The bottom bar SHALL render as a floating pill above the system navigation insets, with soft shadow and a thin translucent border. The selected tab SHALL use a subtle oval surface tint and a Telegram-blue accent for icon and label; the unselected tab SHALL use a transparent background with clear contrasting icon and label. Screen content on root tabs MUST NOT be obscured by the pill.

#### Scenario: Selected tab accent
- **WHEN** the Chat tab is selected
- **THEN** Chat shows the selected surface tint and accent color, and Settings appears unselected (and vice versa when Settings is selected)

#### Scenario: Content clears the pill
- **WHEN** the user scrolls or views content on Chat or Settings
- **THEN** interactive content remains reachable above the floating pill via bottom content padding

### Requirement: Bottom tab TalkBack semantics
Each bottom tab MUST expose TalkBack-friendly semantics: `Role.Tab`, `selected`, a textual label / `contentDescription`, and a minimum touch target of 48dp.

#### Scenario: TalkBack announces tabs
- **WHEN** TalkBack focuses a bottom tab
- **THEN** the control is announced as a tab with its label and selected state

### Requirement: Settings hub with four nested destinations
The Settings root screen SHALL be a hub listing four navigation rows — **Permissions** («Разрешения»), **Models** («Модели»), **LLM**, **Test** («Тест») — each with an icon, title, short subtitle hint, and a trailing chevron. Activating a row SHALL navigate to the corresponding nested screen.

#### Scenario: Hub lists four entries
- **WHEN** the user opens Settings
- **THEN** they see navigation rows for Permissions, Models, LLM, and Test

### Requirement: Permissions holds former setup controls
The former Setup / permissions content (default assistant, accessibility, microphone, contacts, phone, HyperOS/battery hints, version line, and related actions) SHALL live entirely on the Permissions screen with no loss of controls.

#### Scenario: Permissions keeps former setup controls
- **WHEN** the user opens Permissions from Settings
- **THEN** all former Setup permission/status rows and actions are available on that screen

### Requirement: Nested screens hide the pill and support Back
On nested Settings destinations (Permissions, Models, LLM, Test) the floating bottom pill SHALL be hidden. Each nested screen SHALL show a top app bar with the screen title and a Back action that returns to the Settings hub. The system Back gesture/button SHALL likewise return to the Settings hub.

#### Scenario: Pill hidden on nested screen
- **WHEN** the user navigates from Settings to Permissions (or Models / LLM / Test)
- **THEN** the floating bottom pill is not shown and a TopAppBar with Back is visible

#### Scenario: Back returns to Settings hub
- **WHEN** the user activates TopAppBar Back or system Back on a nested Settings screen
- **THEN** navigation returns to the Settings hub

### Requirement: Vox-themed floating pill chrome
The floating bottom pill SHALL take surface, border, and tab colors exclusively from `MaterialTheme.colorScheme` (e.g. `surfaceContainerHigh` / `surfaceVariant` / `surface`, `outlineVariant`, active `primary`, inactive `onSurfaceVariant`). Hard-coded Telegram blues (`#1E2C3A`, `#4EA4F6`) MUST NOT be used.

#### Scenario: Selected tab uses Vox primary
- **WHEN** the Chat tab is selected
- **THEN** Chat uses a `primary`-tinted rounded full-tab surface and `primary` icon/label; Settings appears unselected with `onSurfaceVariant`

### Requirement: Rounded full-tab selection and ripple
Each bottom tab SHALL apply `clip` to a stadium / 50%-rounded shape **before** `clickable` / `selectable`, so press ripple stays inside the rounded tab. The selected fill SHALL wrap icon and label together with a small inner padding (~4.dp), not only the icon.

#### Scenario: Press ripple stays inside rounded tab
- **WHEN** the user presses a bottom tab
- **THEN** the ripple is clipped to the rounded tab and does not draw a rectangle outside the pill

### Requirement: Compact nearly full-width pill proportions
The floating pill SHALL span nearly the full width (`fillMaxWidth` with ~16.dp horizontal inset), sit above navigation insets with a modest bottom inset (~8.dp), and keep a compact height (~58–62.dp) with icon ~22–24.dp, ~2.dp gap, and label ~11–12.sp (`maxLines = 1`). TalkBack semantics (`Role.Tab`, `selected`, `contentDescription`) and ≥48.dp touch targets MUST remain.

#### Scenario: Compact full-bleed proportions
- **WHEN** the user views Chat or Settings with the IME closed
- **THEN** the pill is nearly full-width, about 58–62.dp tall, and content clears it via bottom content padding

### Requirement: Hide floating pill while IME is visible
When the soft keyboard is visible on Chat or Settings, the floating pill SHALL hide and `VoxBottomBarContentGap` SHALL be cleared so Chat input and Send/Voice sit above the keyboard. `MainActivity` MUST use `adjustResize`. Root content SHALL apply IME padding without double-counting navigation-bar insets on the pill. When the IME closes, the pill SHALL return.

#### Scenario: Chat input clears the keyboard
- **WHEN** the user focuses the Chat message field and the IME opens
- **THEN** the floating pill is hidden and Chat input plus Send/Voice remain fully visible above the keyboard

#### Scenario: Pill returns after IME closes
- **WHEN** the IME closes on Chat or Settings hub
- **THEN** the floating pill is shown again and content clears it via bottom content padding

#### Scenario: Nested screens still hide the pill
- **WHEN** the user is on Permissions, Models, LLM, or Test
- **THEN** the floating pill remains hidden whether or not the IME is visible

### Requirement: Telegram-style Settings hub cards
The Settings hub SHALL use a clean «Настройки» title, then grouped cards with ~18–20.dp corners, screen insets, and gaps between groups. Surfaces MUST use Vox elevated tokens only. Each row SHALL show a tonal icon badge, title, subtitle, and clipped rounded ripple. Dividers MUST inset to the text start and MUST NOT follow the last row. Scroll content MUST clear the floating bottom pill.

#### Scenario: Hub lists four destinations in rounded cards
- **WHEN** the user opens Settings
- **THEN** Permissions, Models, LLM, and Test appear as title+subtitle rows with icon badges inside rounded elevated cards

#### Scenario: TalkBack merges settings row text
- **WHEN** TalkBack focuses a Settings hub row
- **THEN** title and subtitle are announced together as one actionable item

### Requirement: Nested settings share the same visual language
Permissions, Models, LLM, and Test SHALL keep Back to the Settings hub and present content in the same grouped rounded-card language. Existing controls and behavior MUST remain without functional regression.

#### Scenario: Nested screen keeps Back and logic
- **WHEN** the user opens Permissions (or Models / LLM / Test) from Settings
- **THEN** a Back action returns to the Settings hub and all prior controls on that screen remain usable inside the updated card chrome

### Requirement: Three-tab root bottom navigation
The app SHALL expose exactly three root bottom-navigation destinations: **Chat** («Чат»), **Plan** («План»), and **Settings** («Настройки»).

#### Scenario: Root tabs are Chat, Plan, and Settings
- **WHEN** the user is on a root destination (Chat, Plan, or Settings hub)
- **THEN** the floating bottom pill is visible and contains exactly three tabs labeled «Чат», «План», and «Настройки»

### Requirement: Plan tab badge and TalkBack label
When there are active or paused plan tasks, the Plan tab MAY show a compact numeric badge. TalkBack semantics MUST keep `Role.Tab`, `selected`, and a label that includes the badge count when present.

#### Scenario: Badge announced
- **WHEN** there are three paused/active plan tasks and TalkBack focuses the Plan tab
- **THEN** the announcement includes the Plan label and the count

### Requirement: Four root tabs including Memory
The floating bottom pill SHALL expose exactly four root tabs — Chat, Plan, Memory, Settings — using `MaterialTheme.colorScheme`, stadium clip-before-clickable, ~58–62.dp height, ≥48.dp touch targets, and IME hide behavior. Nested Settings destinations MUST continue to hide the pill.

#### Scenario: Memory tab is reachable
- **WHEN** the user selects the Memory tab
- **THEN** the Memory screen opens, the tab is selected, and TalkBack announces «Память»

#### Scenario: Nested screens still hide the pill
- **WHEN** the user is on Permissions, Models, LLM, or Test
- **THEN** the floating pill remains hidden whether or not the IME is visible

### Requirement: Permissions cards with status pills
Each permission SHALL be its own clear card/block with a high-contrast status pill (connected/enabled with check vs required/warning). Status text MUST NOT duplicate «Готово — Готово».

#### Scenario: Connected vs required is glanceable
- **WHEN** microphone is granted and contacts are denied
- **THEN** microphone shows a connected pill and contacts shows a required/warning pill without duplicated status wording

### Requirement: Permissions summary and bottom clearance
The Permissions screen top SHALL show a compact connected/required summary plus the TalkBack coexistence note. Action buttons SHALL be primary when not connected and tonal/outlined when connected. The Android 13+ / HyperOS restricted-settings hint MUST live only inside the accessibility-service card. Scroll content MUST clear the system gesture bar via bottom padding / `navigationBarsPadding()`.

#### Scenario: Bottom card clears gesture bar
- **WHEN** the user scrolls to the last permission card
- **THEN** the card remains fully above the system navigation/gesture inset

#### Scenario: Summary reflects counts
- **WHEN** three of five tracked permissions are connected
- **THEN** the summary announces connected and required counts for TalkBack

### Requirement: Nested Plan and Memory destinations
The app SHALL expose nested destinations under Plan and Memory: Plan completed list, Plan task create/edit, and Memory fact create/edit. These destinations MUST NOT appear as root bottom-bar tabs. The floating bottom pill MUST stay hidden on all nested Plan/Memory routes (same policy as nested Settings). System Back and toolbar Back MUST pop to the parent Plan or Memory root (or Completed when editing from there).

#### Scenario: Nested plan routes hide the pill
- **WHEN** the user is on Plan completed or a Plan task editor
- **THEN** the floating pill is hidden whether or not the IME is visible

#### Scenario: Nested memory routes hide the pill
- **WHEN** the user is on a Memory fact editor
- **THEN** the floating pill is hidden whether or not the IME is visible

#### Scenario: Root tabs unchanged
- **WHEN** the app starts on the main graph
- **THEN** root tabs remain exactly Chat, Plan, Memory, Settings

### Requirement: Default apps settings navigation
The Settings hub SHALL include a compact destination «Приложения по умолчанию». Nested screens for the category list and per-category app picker SHALL use Back navigation, hide the floating bottom pill, keep touch targets ≥48.dp, and expose TalkBack semantics (`contentDescription`, `Role.Button`, selected state where applicable). Rows SHALL stay compact (≤2 lines) using shared compact list / settings chrome patterns and `MaterialTheme.colorScheme` only.

#### Scenario: Open default apps from Settings
- **WHEN** the user opens Settings and taps «Приложения по умолчанию»
- **THEN** the category list screen opens with Back to the Settings hub and the bottom pill is hidden

#### Scenario: Pick app for a category
- **WHEN** the user opens a category, searches, and taps an app (or «Не выбрано»)
- **THEN** the selection is saved immediately and navigation returns to the category list

### Requirement: Settings Language destination
The Settings hub SHALL include a Language nested destination. Floating bottom bar SHALL hide on the Language route. `VoxNavigation.titleResFor` SHALL resolve a title for Language. Release E2E smoke SHALL assert Language is among `settingsHubDestinations`.

#### Scenario: Language is a hub destination
- **WHEN** navigation policy is inspected
- **THEN** `language` is in `settingsHubDestinations`, hides the bottom pill, and has a non-null title resource

#### Scenario: Release E2E hub count
- **WHEN** Release E2E smoke asserts Settings hub destinations
- **THEN** the list includes Language and matches `VoxNavigation.settingsHubDestinations`

### Requirement: System APIs And MCP Settings Destinations
The Settings hub SHALL include nested destinations `system_apis`, `app_functions`, and `mcp_servers`, plus detail route `mcp_server_edit/{serverId}`. The floating bottom bar SHALL hide on these routes. `VoxNavigation.titleResFor` SHALL resolve titles for them. Release E2E smoke SHALL assert the hub destinations.

#### Scenario: Hub lists System APIs, AppFunctions, and MCP
- **WHEN** `settingsHubDestinations` is inspected
- **THEN** it includes `system_apis`, `app_functions`, and `mcp_servers` and hides the bottom pill on those routes and on `mcp_server_edit/*`

### Requirement: On-device LLM settings destination
The Settings hub SHALL include a nested destination for on-device LLM management (`on_device_llm`) in addition to existing destinations (permissions, system APIs, AppFunctions, MCP, default apps, language, models, cloud LLM, test).

#### Scenario: Hub lists on-device LLM
- **WHEN** the user opens Settings
- **THEN** a row «On-device LLM» / «Локальная LLM» navigates to the on-device LLM screen and the floating bottom bar is hidden on that nested route

#### Scenario: Destination count
- **WHEN** navigation tests assert `settingsHubDestinations`
- **THEN** the list includes `on_device_llm` and the documented count matches the hub (10 destinations)

### Requirement: Above-pill content gap
Root tab content bottom inset MUST reserve floating-pill height, outer bottom padding, system navigation-bar inset, and an explicit above-pill gap of about 10–12.dp while the pill is visible. When the IME is open the pill is hidden and content uses `imePadding()` without that pill reservation.

#### Scenario: Closed keyboard reserves pill plus gap
- **WHEN** a root tab is shown and the IME is closed
- **THEN** content bottom padding clears the pill, navigation bars, and leaves ~10–12.dp above the pill

#### Scenario: Open keyboard drops pill reservation
- **WHEN** the IME becomes visible on a root tab
- **THEN** the floating pill is hidden and content bottom padding no longer reserves the pill gap
