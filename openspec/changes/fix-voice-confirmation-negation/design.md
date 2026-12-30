# Design — Unambiguous voice consent

## Context

VoiceConfirmationMatcher accepts «не подтверждаю» because positive tokens win before negation. The overlay converts that mistake into a definitive command. Can be reviewed independently.

## Goals / Non-Goals

- Goal — Accept only explicit assent to a pending action and keep mixed or unclear replies from authorizing it.
- Scope — preserve unrelated Vox behavior and existing user data.

## Decisions

Route overlay and typed replies through one matcher. Handle vetoes before whole-phrase RU/EN assent and remove the permissive prefix fallback in ConfirmationGuard.

Preserve the complete utterance until the agent checks it against a pending request. Never allow arbitrary suffixes after a consent word. Explicit refusals cancel and conflicting replies repeat the localized summary. Without a pending request, consent vocabulary does not bypass task accounting.

Serialize request publication, resolution and clearing on the guard. Match by instance identity so an old reply cannot claim a replacement with identical arguments. Execute outside the lock. Retire the speech generation when either input path submits. Explicit dismiss and Stop discard the runner and clear consent, while temporary backgrounding preserves the existing automation lifecycle.

## Risks / Trade-offs

A narrow vocabulary may reprompt users. Retain tested variants such as «да, конечно» and repeat the action summary on uncertainty.

## Verification

Exercise ambiguous replies, punctuation, late STT callbacks and ordinary commands containing «да» through both input paths. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
