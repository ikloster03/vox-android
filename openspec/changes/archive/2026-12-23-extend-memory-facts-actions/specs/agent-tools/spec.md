## ADDED Requirements

### Requirement: Extended durable memory facts
`MemoryFact` SHALL include `category`, `source`, and `updatedAt` with safe defaults so legacy `memory.json` loads. `ChatMemoryStore` CRUD MUST preserve metadata, bump `updatedAt` on edits, and dedupe by normalized text. Prompt injection MUST stay compact plain text, fresh-first, and capped.

#### Scenario: Legacy memory.json loads
- **WHEN** `memory.json` contains only `id`, `text`, and `createdAt`
- **THEN** facts load with `category=OTHER`, `source=MANUAL`, and `updatedAt=createdAt`

#### Scenario: Prompt facts stay bounded and fresh-first
- **WHEN** more facts exist than the prompt cap
- **THEN** `memoryFactsForPrompt` returns at most the cap, ordered by `updatedAt` descending, as plain text only

### Requirement: Background auto fact extraction
After each completed user+assistant turn the app SHALL schedule a non-blocking IO background extract that asks the LLM for strict JSON ops (`add` / `update` / `delete` / empty skip), applies only durable user facts, logs via `VoxDebugLog`, skips `local-stub` and blank/technical turns, and never crashes the session on network/parse errors.

#### Scenario: Durable fact is added in background
- **WHEN** a completed turn reveals a durable preference and the active LLM is not `local-stub`
- **THEN** an async extract runs and may persist an `AUTO` fact without delaying TTS

#### Scenario: One-shot command is skipped
- **WHEN** the turn is only a one-shot command with no durable user info
- **THEN** the extractor returns/applies an empty op list and logs skip

#### Scenario: Stub and bad JSON do not break the turn
- **WHEN** the provider id is `local-stub` or the LLM returns malformed JSON
- **THEN** no crash occurs, the user reply/TTS still completes, and invalid ops are ignored
