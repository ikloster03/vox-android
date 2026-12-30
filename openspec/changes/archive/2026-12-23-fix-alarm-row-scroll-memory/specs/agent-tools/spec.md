## ADDED Requirements

### Requirement: ui_action Scroll Without Node Picks Scrollable Container
When `ui_action` is invoked with action `scroll` / `scroll_down` / `scroll_up` (or an equivalent scroll `direction`) and `node` is omitted, the tool MUST NOT return `error: node required`. It MUST select a suitable `scrollable=true` node from the current distilled tree (preferring the largest visible area) and perform the scroll on that node. If no scrollable node exists, it MAY return a clear scroll failure — still not `node required`.

#### Scenario: scroll without node on a list screen
- **WHEN** the agent calls `ui_action` with `action=scroll` and no `node`
- **THEN** Vox scrolls the largest visible `scrollable=true` container and returns a human-readable success (or a scroll failure if none/unavailable)

### Requirement: Prompt Requires Row Match For List Toggles
The agent system prompt (RU and EN) SHALL instruct the model that before tapping a list switch/button it MUST match `"row"` and vertical bounds `top..bottom`, and after the tap MUST `read_screen` again to verify the intended row changed state (e.g. alarm `16:30` became Off/Выключено).

#### Scenario: Prompt mentions row verification
- **WHEN** the agent system prompt is built for RU or EN
- **THEN** it mentions the `row` field (and bounds) for list controls and post-tap `read_screen` verification

### Requirement: Tool Fallback And Chat Never Expose Raw Step Glue
When the ReAct loop falls back to tool outputs (empty model content) or when assistant text is stored in chat memory, the system MUST NOT present a raw concatenation of tool step phrases and technical errors (e.g. `error: node required`, «Прокручиваю экран», «Нажимаю …»). It MUST emit a short localized human summary instead.

#### Scenario: Fallback after open_app + failed scroll + clicks
- **WHEN** tool outputs include `Открыто: Часы`, `error: node required`, and step speech like «Прокручиваю экран» / «Нажимаю Включено» and the model returns empty content
- **THEN** `assistantText` and the stored chat turn do not contain `error: node required` or the raw step glue; they contain a human localized summary
