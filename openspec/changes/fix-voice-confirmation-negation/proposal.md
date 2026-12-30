# Proposal — Unambiguous voice consent

## Why

VoiceConfirmationMatcher accepts «не подтверждаю» because positive tokens win before negation. The overlay converts that mistake into a definitive command.

## What Changes

- Accept only explicit assent to a pending action and keep mixed or unclear replies from authorizing it.
- Exercise ambiguous replies, punctuation, late STT callbacks and ordinary commands containing «да» through both input paths.

## Capabilities

### New Capabilities



### Modified Capabilities

- `agent-tools` — Accept only explicit assent to a pending action and keep mixed or unclear replies from authorizing it.

## Impact

Roadmap 01/24. Can be reviewed independently. Route overlay and typed replies through one matcher. Handle vetoes before whole-phrase RU/EN assent and remove the permissive prefix fallback in ConfirmationGuard.
