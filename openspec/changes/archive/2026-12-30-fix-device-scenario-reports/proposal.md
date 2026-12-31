# Proposal: Fix device scenario report failures (Xiaomi 17 / HyperOS)

## Why

Owner device reports on Xiaomi 17 / Android 16 / HyperOS / TalkBack (Vox 0.28.0)
show false successes and untested paths after Scenarios (#79) + media cleanup:

1. Apps report `app_closed=yes cleanup_detail=already_background` while still in
   Recents and running — background ≠ closed.
2. Media scenarios never start (`no_play_control`) for VLC, Ya.Music, YouTube.
3. Status contradictions: optional `next` makes whole media UNSUPPORTED; notification
   controls mark steps PASSED then scenario UNSUPPORTED; timer.stop PASSED after
   timer.start FAILED.
4. Xiaomi Clock tab/FAB/timer/stopwatch/world-city cleanup failures.
5. Gmail search `set_text_failed`; Yandex Browser `title_missing` (example.com
   unreachable — use google.com).
6. Idle a11y snapshots every ~4 s with no task running.

## What Changes

1. **Real app close** — HOME → Recents dismiss (HyperOS `com.miui.home`) → HOME →
   `killBackgroundProcesses`; verify card gone; `closed_via=recents_dismiss|kill_bg|none`;
   never close Vox; never Clear All; failed close → batch `COMPLETED_WITH_ERRORS`.
2. **Media start strategies** — play/shuffle/library/first playable item fallbacks;
   verify via media session or toggled pause; then pause/next/notification steps;
   media cleanup still pauses only own playback.
3. **Honest statuses** — `next` optional (`PASSED` + `next:UNSUPPORTED`); notification
   scenario PASSED when controls passed; shade dismiss via BACK/DISMISS_SHADE;
   dependents SKIPPED with `prerequisite_failed`.
4. **Xiaomi Clock** — tab by text/desc/selected (no ViewPager scroll); timer duration
   then start; stopwatch start by desc/id/round button; world-city cleanup must remove
   the added city (leftover → errors). No Vox-owned alarms.
5. **Gmail** — tap search → re-resolve EditText → SET_TEXT / IME paste fallback.
6. **Browser** — `https://google.com`; title/domain via omnibox or heading.
7. **Idle snapshots** — distill only while task/explorer/scenario active or on demand.

## Capabilities

- `app-explorer` (modify) — close contract, closed_via, media start, status semantics
- `accessibility-snapshot` (modify) — no idle periodic distill

## Impact

`:app` (cleanup, scenarios, packs, formatters, tests), `:feature-a11y` (snapshot
gating, Recents helpers), OpenSpec, AndroidManifest `KILL_BACKGROUND_PROCESSES`.

## Out of scope

- Clear-all Recents
- Closing Vox itself
- Global media pause
- Device merge / on-device verification by this agent
