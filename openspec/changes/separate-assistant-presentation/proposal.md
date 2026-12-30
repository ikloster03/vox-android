# Proposal — Assistant presentation lifecycle

## Why

AssistantOverlayScreen coordinates speech events while the runtime also manages agent work. Host recreation can duplicate prompts or restart listening.

## What Changes

- Keep rendering independent of ongoing execution and restrict listening to an active input or confirmation window.
- Verify rotation, text mode, hide, dialer handoff, confirmation and TalkBack focus with fake speech callbacks and on device.

## Capabilities

### New Capabilities



### Modified Capabilities

- `voice-overlay` — Keep rendering independent of ongoing execution and restrict listening to an active input or confirmation window.

## Impact

Roadmap 22/24. Related implementation steps 16, 18. Expose immutable presentation state and typed events through a lifecycle-aware host adapter and screen ViewModel. Keep the service-owned execution, speech resources and cancellation authority outside the view and identify consumable effects by session.
