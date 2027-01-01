# Device checklist — TalkBack / overlay (Xiaomi 17)

Target: **Xiaomi 17 / Android 16 / HyperOS 3.0.303.0 / TalkBack**.
Use only test data named `Vox тест …` (never real contacts or production chats).

These steps stay **unticked** in `tasks.md` until run on a physical device.

## Safe prep

1. Enable TalkBack.
2. Open Vox; grant Accessibility + Microphone if prompted.
3. Create disposable Plan rows titled `Vox тест удаление` and `Vox тест пауза` (delete later).
4. For messaging checks use Saved Messages / a dedicated test chat labeled `Vox тест чат` — never family chats.

## Overlay attach / geometry

1. Start any Plan task (`Vox тест пауза`); confirm the action overlay attaches.
2. Rotate or open Recents briefly; overlay geometry must stay valid (no crash on tiny bounds).
3. Pause / Stop: overlay must disappear **immediately** (no leftover focusable window).

## TalkBack coexistence

1. With TalkBack on, swipe explore the Vox chat / Plan screens.
2. Confirm the action overlay is **not** announced / does not steal focus from the foreground app.
3. Stop the task; TalkBack focus returns to the previous window without fighting.

## STT mic lifecycle

1. Open the assistant overlay; start entering a task by voice — mic listens.
2. Switch to typed input or background Vox — mic **stops**.
3. Complete or cancel a task — mic does **not** auto-restart after TTS.
4. Refuse a delete confirmation (`отмена`), then ignore any late spoken «подтверждаю» — no delete, no mic restart.
5. During a yes/no confirmation listen, switch to typed input — mic **stops** immediately; no auto-listen restart after typing or after a late STT callback.

## Messaging / Telegram goal-state

1. In `Vox тест чат`, draft `Vox тест сообщение`.
2. Switch recipient / leave composer uncleared after a failed Send — Vox must report unverified / partial, **not** «отправлено».
3. Resume the Plan row — no second blind Send for the same chat+text.

## Plan status

1. Force-stop mid-run so a row stays `IN_PROGRESS`; relaunch Vox — orphan recovers to `PAUSED`.
2. Delete `Vox тест удаление` by voice — confirmation is required; `отмена` leaves the row intact.

## Delayed microphone and stale consent

1. Background the overlay as a confirmation prompt finishes speaking. Check the system microphone indicator stays off.
2. With microphone permission denied, verify a confirmation prompt cannot start recognition.
3. Let automatic confirmation recognition time out, then say «да». The action must remain pending until explicit input.

## Still needs on-device verification

- Overlay attach / geometry
- TalkBack coexistence
- STT mic lifecycle (incl. late STT after refuse; mic after typing during confirmation)
- Messaging / Telegram goal-state on HyperOS 3.0.303.0
- Plan orphan → PAUSED + delete confirm
