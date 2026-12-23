# Tasks: refactor-plan-memory-compact-lists

## 1. OpenSpec
- [x] 1.1 Draft proposal, tasks, delta specs (`compact-list-ui`, `task-plan`, `chat-ui`, `app-navigation`)
- [x] 1.2 `openspec validate refactor-plan-memory-compact-lists --strict`

## 2. Shared chrome
- [x] 2.1 `VoxCompactListStyle` metrics (touch ≥48.dp, FAB above-pill gap 12–16.dp, list bottom clearance)
- [x] 2.2 `CompactListRow` (title + subtitle, maxLines=1, ellipsis, optional trailing IconButtons, Role.Button)
- [x] 2.3 `CompactNavLinkRow` (title + count, chevron, ≥48.dp)
- [x] 2.4 `VoxAbovePillFab` (primary FAB +, contentDescription, bottom end padding above pill)

## 3. Navigation
- [x] 3.1 Routes: `plan_completed`, `plan_task/{taskId|new}`, `memory_fact/{factId|new}`
- [x] 3.2 Hide floating pill on nested Plan/Memory destinations
- [x] 3.3 Wire NavHost + Back via `SettingsSubScreenScaffold` / popBackStack

## 4. Plan UI
- [x] 4.1 Compact open-task list; remove top Add button; FAB opens create screen
- [x] 4.2 Completed link row → `PlanCompletedScreen`
- [x] 4.3 `PlanTaskEditorScreen` (edit fields, resume/stop, delete with confirm)
- [x] 4.4 Delete icon for every status; active/paused delete cancels run + overlay

## 5. Memory UI
- [x] 5.1 Compact fact list + FAB; remove inline add card
- [x] 5.2 `MemoryFactEditorScreen` (create/edit/save/delete-with-confirm)
- [x] 5.3 `ChatMemoryStore.editFact`

## 6. Tests
- [x] 6.1 Unit: compact style metrics, Plan/Memory row formatters, nested routes / pill hide
- [x] 6.2 Unit: `editFact`; delete-any-status contracts remain covered
- [x] 6.3 Release E2E: root tabs unchanged; nested routes hide pill

## 7. Verification
- [x] 7.1 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 7.2 `./gradlew releaseE2eSmokeTest` ×2
