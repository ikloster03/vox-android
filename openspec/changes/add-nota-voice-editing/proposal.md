# Proposal — Nota voice editing for Vox Notes

## Why

A listener who remembers «купить молоко» should be able to correct that passage without knowing its paragraph number. Vox already edits fragments, but a first-match replacement can change the wrong passage when several sound alike.

## What Changes

- Adopt the Russian commands from [Nota draft-nota-01, §§3–12](https://github.com/ikloster03/rfc-vui-nota/blob/380ef68fa1382df3822625015c233f1127ee34c7/draft-nota-01.ru.md) in an explicit editing session. Keep ordinary dictation, assistant requests and existing note tools usable outside this mode.
- Start with built-in Vox Notes. Let a listener read, navigate, edit by phrase or position, move text between notes and undo or redo whole edits by voice.
- For «удали абзац где “купить молоко”», distinguish matching paragraphs by ear. After the user picks one, play the change in context and wait for explicit consent. A choice alone never deletes text.
- Reuse the same dialogue for an explicitly selected plain-text field in another app when its adapter can verify the target and result. Limit actions to what the field supports. Never submit the form or send a draft.

## Capabilities

### New Capabilities

- [nota-voice-editing](specs/nota-voice-editing/spec.md) — command language, target resolution, spoken review and session history.
- [offline-notes](specs/offline-notes/spec.md) — add the Vox Notes binding to the capability introduced by [add-offline-sqlite-notes](../add-offline-sqlite-notes/specs/offline-notes/spec.md), still pending archive.
- [external-text-editing](specs/external-text-editing/spec.md) — optional, capability-checked access to one external field.

### Modified Capabilities

None of the published requirements change. The stricter consent vocabulary applies only inside Nota. Default-app routing, general tool confirmation and whole-note deletion keep their existing contracts.

## Impact

This proposal adds OpenSpec artifacts only. Implementation would involve the Notes editor and session routing in `:app`, local storage in `:core-data`, speech and agent boundaries, and optionally `:feature-a11y`. No new remote service is required. Review the [design](design.md) and [implementation tasks](tasks.md) before enabling either host.
