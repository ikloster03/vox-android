# Tasks: redesign-tasks-todoist-and-quick-add

## 1. OpenSpec
- [x] 1.1 Draft proposal, tasks, delta specs (`quick-add-ui`, `offline-tasks`, `task-plan`, `chat-ui`, `compact-list-ui`)
- [x] 1.2 `openspec validate redesign-tasks-todoist-and-quick-add --strict`

## 2. Shared Quick-Add
- [x] 2.1 `VoxQuickAddLogic` (canSubmit, trim, chip ids) — unit-tested
- [x] 2.2 `VoxQuickAddSheet` Compose: elevated card, drag handle, imePadding, autofocus, borderless field, chips row, primary submit, TalkBack
- [x] 2.3 RU+EN strings for placeholders / chip a11y / submit

## 3. Tasks Todoist UI
- [x] 3.1 View filters: Inbox / Today / Upcoming / Project (+ `TaskDueFilter.UPCOMING`)
- [x] 3.2 Header + horizontal filter pills + overflow menu (share list / completed toggle / projects)
- [x] 3.3 Card-style task rows (circular checkbox, ≤2 lines, press highlight)
- [x] 3.4 FAB opens Tasks Quick-Add (title, description chip, project chip, date chip, submit)
- [x] 3.5 Task detail ModalBottomSheet (project chip, editable title, dates, description/share/delete+confirm)
- [x] 3.6 Preserve SQLite store, voice tools, default Tasks app = Vox

## 4. Memory + Plan Quick-Add
- [x] 4.1 Memory Facts FAB → Quick-Add («Новый факт» + optional category chip); edit stays full-screen
- [x] 4.2 Plan FAB → Quick-Add («Новая задача в план» + optional details/note chips); edit stays full-screen

## 5. Tests
- [x] 5.1 Unit: Quick-Add submit logic for Tasks / Memory / Plan payloads
- [x] 5.2 Unit: Tasks view filtering (Inbox / Today / Upcoming / Project)
- [x] 5.3 Unit: task detail patch helpers; StringsParity
- [x] 5.4 Release E2E: root tabs unchanged; nested routes still hide pill

## 6. Verification
- [x] 6.1 `openspec validate redesign-tasks-todoist-and-quick-add --strict`
- [x] 6.2 `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] 6.3 `./gradlew releaseE2eSmokeTest` ×2
