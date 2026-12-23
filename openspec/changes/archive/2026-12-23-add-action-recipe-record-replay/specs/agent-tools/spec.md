## ADDED Requirements

### Requirement: Recipe match gate before ReAct screen loop
Non-confirmation turns SHALL attempt recipe match/local replay before `AgentOrchestrator.handleUserText`. Confirmation tokens MUST skip matching. Full local success skips LLM screen analysis; replay miss MUST call the orchestrator with completed-step context.

#### Scenario: Confirmation tokens skip recipe match
- **WHEN** the utterance is a confirmation/cancel token for a pending sensitive tool
- **THEN** recipe matching is skipped and the confirmation guard path runs unchanged

#### Scenario: Replay miss continues via orchestrator with step context
- **WHEN** local replay stops mid-recipe due to rematch/package/version failure
- **THEN** `handleUserText` is called with context of completed steps and the current screen snapshot
