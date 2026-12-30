## ADDED Requirements

### Requirement: Analyze Screen Vision Tool
The registry SHALL expose safe `analyze_screen_vision(question)` that runs security checks, captures a RAM-only screenshot when allowed, sends question + screen dimensions to the Vision LLM, and returns ONLY compact textual analysis to the ReAct loop. Base64 / image bytes SHALL NEVER appear in history, ChatMemory, ActionMemory, or logs.

#### Scenario: Tool returns text without Base64 in history
- **WHEN** `analyze_screen_vision` succeeds
- **THEN** the tool message content is compact text analysis only and contains no Base64 or raw image payload

### Requirement: Vision Fallback-Only Gating
The agent SHALL use `analyze_screen_vision` only as a fallback when the latest `read_screen` is empty/sparse (≤3 nodes or no meaningful clickable/text), OR `StallDetector` stalled, OR the user explicitly asked for visual inspection. Prompts (RU+EN) SHALL require `read_screen` first and coordinate taps via `ui_action` `(x, y)`.

#### Scenario: Sparse tree allows vision fallback
- **WHEN** the latest `read_screen` result has ≤3 nodes or no meaningful clickable/text elements and vision is enabled
- **THEN** the agent MAY call `analyze_screen_vision` as a fallback

#### Scenario: Prompt requires read_screen first
- **WHEN** the RU or EN system prompt is built
- **THEN** it instructs always trying `read_screen` first and using `analyze_screen_vision` only as a fallback

### Requirement: Coordinate Tap From Vision
`ui_action` SHALL accept optional screen-pixel coordinates `x` and `y` (with `action` click/tap) to gesture-tap that point without a distilled node id.

#### Scenario: Tap at vision coordinates
- **WHEN** `ui_action` is called with `action=tap` (or `click`) and numeric `x`/`y` screen pixels
- **THEN** the device performs a gesture tap near that point without requiring a node id

### Requirement: No TTS Dump Of Entire Screen
The assistant SHALL NOT read all screen nodes aloud via TTS unless the user explicitly asked to read the screen. Vision analysis is for the ReAct loop / brief answers — not a full node dump.

#### Scenario: Vision analysis is not auto-spoken as a full dump
- **WHEN** `analyze_screen_vision` returns a multi-element analysis and the user did not ask to read the screen
- **THEN** the assistant does not TTS-read the entire analysis as a node-by-node dump
