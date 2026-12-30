# Design — Unambiguous voice consent

## Context

VoiceConfirmationMatcher accepts «не подтверждаю» because positive tokens win before negation. The overlay converts that mistake into a definitive command. Can be reviewed independently.

## Goals / Non-Goals

- Goal — Accept only explicit assent to a pending action and keep mixed or unclear replies from authorizing it.
- Scope — preserve unrelated Vox behavior and existing user data. This proposal authorizes no implementation or release.

## Decisions

Route overlay and typed replies through one matcher. Handle vetoes before anchored RU/EN assent and remove the permissive prefix fallback in ConfirmationGuard.

## Risks / Trade-offs

A narrow vocabulary may reprompt users. Retain tested variants such as «да, конечно» and repeat the action summary on uncertainty.

## Verification

Exercise ambiguous replies, punctuation, late STT callbacks and ordinary commands containing «да» through both input paths. Run lintDebug, testDebugUnitTest and assembleDebug. Run releaseE2eSmokeTest twice and record device checks for affected surfaces.
