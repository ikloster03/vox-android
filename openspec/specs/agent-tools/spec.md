# agent-tools

## Purpose

ReAct agent loop, tool registry, confirmation, and anti-hallucination guards.

## Requirements

### Requirement: Safe Tools Execute Immediately
Safe tools (`call_contact`, `create_note`, `get_weather`, `get_current_time`, `open_app`, `ui_action`, `read_screen`, `open_url`, `wait_for`, …) SHALL execute without a confirmation gate. `get_current_time` MUST remain a local, non-UI, non-hanging SAFE tool.

#### Scenario: call_contact without confirmation
- **WHEN** the LLM calls `call_contact`
- **THEN** the tool runs in the same turn and `awaitingConfirmation` is false

#### Scenario: get_current_time is local
- **WHEN** `get_current_time` executes
- **THEN** it returns the current local date/time/timezone string without opening apps or calling Accessibility

### Requirement: Strip And Retry On Fake tools_used
The system SHALL strip `[tools_used: …]` / `[past_action_completed …]` from user-visible and LLM history text, and SHALL corrective-retry when the model narrates a device action with empty tools.

#### Scenario: Hallucinated call narrative triggers tool
- **WHEN** the model replies «Звоню маме» with `tools=[]`
- **THEN** the orchestrator issues a corrective reminder and obtains a real `call_contact` tool call before finishing

### Requirement: Plan and execution-control tools
The agent tool registry SHALL include plan and execution-control tools: `list_plan_tasks`, `add_plan_task`, `edit_plan_task`, `delete_plan_task`, `pause_current_task`, `get_last_action`, and `resume_plan_task`, with sensitivities SAFE except `delete_plan_task` which is SENSITIVE.

#### Scenario: Safe plan mutations without confirm
- **WHEN** the model calls `add_plan_task` or `edit_plan_task` or `pause_current_task` or `resume_plan_task` or `get_last_action` or `list_plan_tasks`
- **THEN** the tool executes without ConfirmationGuard confirmation

#### Scenario: Sensitive plan delete
- **WHEN** the model calls `delete_plan_task`
- **THEN** execution waits for explicit confirmation before deleting

### Requirement: System prompt covers Plan and pause/resume
The default system prompt SHALL instruct the model to use the new tools for «добавь в план», «что в плане», «измени/удали задачу», «пауза», «что делалось последнее?», and «продолжи», and SHALL remind that deletions require the sensitive tool (not a plain-text confirm question with empty tools).

#### Scenario: Pause request uses tool
- **WHEN** the user says «поставь на паузу»
- **THEN** the model is expected to call `pause_current_task` (or equivalent control path) rather than only narrating a pause

### Requirement: ICU-safe user-facing speech sanitizer
`UserFacingSpeechSanitizer` and other production `Regex` / `Pattern.compile` patterns used at class init or on the agent hot path MUST be compatible with Android ICU (`com.android.icu.util.regex`). Literal `}` and `]` outside a character class or quantifier MUST be escaped. Patterns that JVM accepts but Android ICU rejects MUST NOT ship.

#### Scenario: Sanitizer class loads
- **WHEN** the process loads `UserFacingSpeechSanitizer`
- **THEN** no `PatternSyntaxException` is thrown and `forSpeech` can sanitize a screen-context dump

#### Scenario: Regression guards bare braces
- **WHEN** unit tests inspect sanitizer regex sources (or equivalent compiled patterns)
- **THEN** they fail if a literal unescaped `}` or `]` would break Android ICU

### Requirement: Default apps in agent system context
The agent system prompt SHALL include current Vox default apps with labels and `packageName` when any are set, including browser and the extended categories (local/streaming music and video, SMS, audiobooks, health, blood glucose, weather).

#### Scenario: Prompt lists defaults
- **WHEN** messenger default is Telegram (`org.telegram.messenger`)
- **THEN** the system prompt contains a block naming that messenger default with package

#### Scenario: Prompt lists browser default
- **WHEN** browser default is set to Chrome
- **THEN** the system prompt block includes the browser category label and package

#### Scenario: Prompt lists blood glucose default
- **WHEN** blood glucose default is set to an Ottai package
- **THEN** the system prompt block includes that category label and package

### Requirement: Use Vox default without re-asking
When a category default is set and the user does not name another app or channel, the agent SHALL use that default immediately and MUST NOT ask which app or channel to use.

#### Scenario: Messenger default without naming channel
- **WHEN** messenger default is Telegram and the user says «отправь сообщение жене Доброе утро»
- **THEN** the agent uses Telegram without asking «Через что отправить…»

#### Scenario: Browser default for open site or search
- **WHEN** browser default is set and the user asks to open a site, search the web, or open the browser without naming an app
- **THEN** the agent uses `open_url` and/or that browser `packageName` without asking which browser to use

#### Scenario: SMS default for send SMS
- **WHEN** SMS default is set and the user says «отправь СМС маме…» without naming another app
- **THEN** the agent uses that SMS `packageName` (for example via `open_app`) without asking which SMS app to use

#### Scenario: Notes default package
- **WHEN** notes default is a specific package and the user asks to create a note without naming an app
- **THEN** note creation prefers that `packageName`

#### Scenario: Clocks default for alarm or timer
- **WHEN** time/clocks default is set and the user asks to set an alarm or timer without naming an app
- **THEN** the agent uses that clock `packageName` (for example via `open_app`) without asking which clock app to use

#### Scenario: Local vs streaming media
- **WHEN** the user asks to play a local music/video file and the matching local category default is set
- **THEN** the agent opens the local music/video default; when the user asks for online/streaming music or video, the agent uses the streaming defaults instead

#### Scenario: Audiobooks default
- **WHEN** audiobooks default is set and the user says «включи аудиокнигу» without naming an app
- **THEN** the agent opens that audiobooks `packageName`

#### Scenario: Blood glucose via open_app and read_screen
- **WHEN** blood glucose default is set and the user asks about sugar/glucose
- **THEN** the agent opens that app and reads the screen (`open_app` + `read_screen`) instead of guessing a value

#### Scenario: Health metrics via open_app and read_screen
- **WHEN** health default is set and the user asks about steps, pulse, or sleep
- **THEN** the agent opens that health app and reads the screen

#### Scenario: Weather app vs get_weather tool
- **WHEN** the user asks «какая погода» / weather facts without asking to open an app
- **THEN** the agent still uses `get_weather`; when the user asks to open or look in the weather app and a weather default is set, the agent uses that weather `packageName` via `open_app`

### Requirement: Explicit app overrides Vox default
When the user explicitly names an app or channel, that request SHALL always override the Vox default for the turn.

#### Scenario: Explicit WhatsApp overrides Telegram default
- **WHEN** messenger default is Telegram and the user says «отправь через WhatsApp…»
- **THEN** the agent follows WhatsApp and does not force the Telegram default

#### Scenario: Explicit Firefox overrides Chrome browser default
- **WHEN** browser default is Chrome and the user says «открой в Firefox…»
- **THEN** the agent follows Firefox and does not force the Chrome default

### Requirement: Unset default keeps clarification
When no default is set for the relevant category, existing clarify-on-ambiguity behavior SHALL remain.

#### Scenario: No default keeps clarification
- **WHEN** no messenger, SMS, or mail default is set and the user says «отправь маме сообщение…» without a channel
- **THEN** the agent asks which channel to use instead of guessing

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

### Requirement: Recipe match gate before ReAct screen loop
Non-confirmation turns SHALL attempt recipe match/local replay before `AgentOrchestrator.handleUserText`. Confirmation tokens MUST skip matching. Full local success skips LLM screen analysis; replay miss MUST call the orchestrator with completed-step context.

#### Scenario: Confirmation tokens skip recipe match
- **WHEN** the utterance is a confirmation/cancel token for a pending sensitive tool
- **THEN** recipe matching is skipped and the confirmation guard path runs unchanged

#### Scenario: Replay miss continues via orchestrator with step context
- **WHEN** local replay stops mid-recipe due to rematch/package/version failure
- **THEN** `handleUserText` is called with context of completed steps and the current screen snapshot

### Requirement: Screen Access Via Tools When Accessibility On
When Accessibility is enabled, the system prompt SHALL state that Vox can use `open_app`, `read_screen`, and `ui_action` for screen/app data. The agent MUST NOT claim missing screen/app access without attempting those tools.

#### Scenario: Timer remaining while Clock is backgrounded
- **WHEN** the user asks how much time is left on a timer and the active a11y tree is only a system island
- **THEN** the model is instructed to `open_app` the Clock default and `read_screen`, not to claim missing screen access

### Requirement: Open Default App For In-App Lookups
If the user asks for data inside an app (timer, alarm, messages, mail, notes, calendar, tasks) and that app is not visible in the current snapshot, the agent SHALL `open_app` using Vox default-apps guidance, then `read_screen`.

#### Scenario: Notes lookup when Notes is not foreground
- **WHEN** the user asks what is in a note and Notes is not the active window
- **THEN** the agent opens the notes default via `open_app` before answering from the screen

### Requirement: Single Retry On False Screen-Access Denial
If the first ReAct reply has empty tool calls, Accessibility is available, and the assistant text claims missing screen/app access, the orchestrator SHALL drop that reply, inject a system reminder to use `open_app` / `read_screen`, and retry once. A second empty-tools denial MUST be returned to the user (no loop).

#### Scenario: False denial nudges once
- **WHEN** the model answers «доступа к экрану … нет» with `tools=[]` on step 1 and Accessibility is on
- **THEN** the orchestrator retries once with a screen-access tool reminder and does not retry again if tools stay empty

### Requirement: Prefer Application Window Over Shallow System Island
When multiple a11y windows exist, window selection SHALL prefer a non-own `TYPE_APPLICATION` tree over a shallow HyperOS/system island (`miui.systemui.plugin`, accessibility overlay, thin `com.android.systemui`), so `read_screen` / clicks are not limited to ~3 island nodes.

#### Scenario: miui.systemui.plugin island under home or app
- **WHEN** windows include `miui.systemui.plugin` with few nodes and another application window with content
- **THEN** the preferred root is the application window, not the island

### Requirement: Agent prompt and copy follow effective locale
The agent system prompt, default-apps prompt block, and user-facing fallback / confirmation guidance messages SHALL be localized for the effective app language (`EN` or `RU`). When effective language is English, the agent SHALL be instructed to reply in English; when Russian, in Russian.

#### Scenario: English default-apps block
- **WHEN** effective language is `EN` and at least one default app is set
- **THEN** `DefaultAppsPromptFormatter` emits an English header and English category labels

#### Scenario: Russian default-apps block
- **WHEN** effective language is `RU` and at least one default app is set
- **THEN** the block uses the Russian header and Russian category labels

#### Scenario: Stored category ids stay stable
- **WHEN** the UI language changes
- **THEN** persisted `DefaultAppCategory.id` values and other JSON identifiers are unchanged

### Requirement: Detect Pseudo Tool Narration Without Tool Calls
When the model returns empty tool calls (`tools=[]`) but the assistant text contains raw UI/command narration (`click <id>`, `long_click <id>`, `open_app`, `type`/`set_text`, `scroll <id>`, or `Открыто:` / `Opened:` claiming an app open), the orchestrator SHALL treat this as a hallucination.

#### Scenario: Alarm request copied from poisoned history
- **WHEN** the user says «Поставь будильник на 16:30» and the model replies `Открыто: Часы\nclick 27\nclick 27` with `tools=[]`
- **THEN** the orchestrator does not accept the turn as success and issues a corrective tool-call reminder

### Requirement: Single Retry Then Honest Failure On Pseudo Execution
The orchestrator SHALL retry once with a system reminder that no tools ran and a real function call is required. If the model again returns empty tools with pseudo-command text, the turn MUST surface a localized failure message (RU/EN) stating that no tool was invoked, and MUST NOT mark the action as successfully completed / speak the raw `click` lines.

#### Scenario: Retry then fail closed
- **WHEN** the first and second replies both contain `click 27` with `tools=[]`
- **THEN** the user sees a localized «tool was not called» error and the step is not reported as Done

### Requirement: Sanitize Raw Commands In Chat History
Assistant turns persisted to chat history and messages loaded into the LLM context MUST NOT contain raw UI command lines (`click <id>`, `type …`, `open_app …` as plain text). Legacy poisoned assistant texts SHALL be rewritten to a short human summary when building LLM history so the user does not need to clear chat.

#### Scenario: Poisoned history no longer teaches DeepSeek
- **WHEN** `chat_history.json` already contains an assistant turn `Открыто: Часы\nclick 27`
- **THEN** `recentMessagesForLlm` returns a sanitized human summary without `click 27`

### Requirement: Native set_alarm And set_timer Tools
The tool registry SHALL expose SAFE tools `set_alarm` (hour, minute, optional message) and `set_timer` (duration seconds, optional message) backed by `AlarmClock.ACTION_SET_ALARM` / `ACTION_SET_TIMER`. The system prompt (RU and EN) SHALL instruct the model to call these tools for alarm/timer requests via function calling and SHALL forbid imitating `click` / `Открыто` / `Opened` in plain text.

#### Scenario: Set alarm via native intent
- **WHEN** the LLM calls `set_alarm` with hour=16 and minute=30
- **THEN** the tool launches `AlarmClock.ACTION_SET_ALARM` and returns a human-readable success (or honest error)

#### Scenario: Prompt forbids pseudo clicks
- **WHEN** the agent system prompt is built
- **THEN** it mentions `set_alarm` / `set_timer` and forbids writing raw `click <id>` / `Открыто:` as a substitute for tool calls

### Requirement: Human-Readable ui_action Results
Successful `ui_action` results recorded for the ReAct loop and chat fallbacks SHALL use short human language (e.g. «Нажал кнопку»), not `click <id>`.

#### Scenario: Click result is human
- **WHEN** `ui_action` click succeeds
- **THEN** the tool output string does not match `click <digits>`

### Requirement: set_alarm And set_timer Wait For Clock UI Before Claiming Success
After launching `AlarmClock.ACTION_SET_ALARM` / `ACTION_SET_TIMER`, the tool MUST NOT return an immediate “saved / set” success. When Accessibility is active, the tool SHALL wait briefly (about 1.8–2.0s) for the clock app window to appear or stabilize (via `ScreenSnapshotWaiter` or equivalent non-main-thread polling), then inspect the current screen snapshot before returning.

#### Scenario: HyperOS opens New alarm confirmation
- **WHEN** `set_alarm` runs and `com.android.deskclock` shows «Новый будильник» / “New alarm” with a confirm control (✓ / Save / OK / Done / …)
- **THEN** the tool result status is `UI_CONFIRMATION_REQUIRED`, includes the current screen snapshot, and explicitly states the alarm is NOT saved yet and the confirm control must be pressed, then verified via `read_screen`

#### Scenario: Silent SKIP_UI with no clock UI
- **WHEN** `set_alarm` / `set_timer` runs with `EXTRA_SKIP_UI` and the foreground package does not switch to a clock app
- **THEN** the tool reports that the system request was sent without opening clock UI (not a verified “saved” claim) and does not invent a list confirmation

#### Scenario: Clock list or running timer visible
- **WHEN** after the intent the clock app shows the alarms list or an already-running timer UI
- **THEN** the tool returns the current snapshot and instructs the agent to verify the requested time is present and enabled (or the timer is running) before telling the user it succeeded

### Requirement: Prompt Forbids Claiming Alarm Or Timer Saved Without Verification
The system prompt (RU and EN) SHALL require that after `set_alarm` / `set_timer` the model never says the alarm/timer is set until save is confirmed. If a confirmation UI appears (e.g. HyperOS «Новый будильник»), the model MUST click the confirm control, then `read_screen` the alarms list and ensure the requested time is present and enabled. If confirmation or list verification fails, the model MUST honestly report where it stopped.

#### Scenario: Prompt mentions UI confirmation and list check
- **WHEN** the agent system prompt is built for RU or EN
- **THEN** it mentions `UI_CONFIRMATION_REQUIRED` or equivalent confirmation/list verification rules for `set_alarm` / `set_timer` and forbids unverified “alarm set” / «будильник поставлен» claims

### Requirement: Prefer System API And MCP Over UI Clicks
When a working native System API tool, AppFunctions tool, or an enabled MCP tool can fulfill the user request (contacts, calls, SMS, calendar, media, AppFunctions, remote task managers such as Singularity), the agent SHALL call that tool directly instead of driving the app UI via `open_app` / `read_screen` / `ui_action`.

#### Scenario: Prompt documents API/MCP priority
- **WHEN** the system prompt is built for RU or EN
- **THEN** it instructs the model to prefer System API, AppFunctions (`list_app_functions`, `execute_app_function`), and MCP tools over UI clicks when available

### Requirement: send_sms Channel Policy
`send_sms` SHALL be SAFE. The agent SHALL call it when the user explicitly asks to send SMS, or when SMS is the resolved default channel; otherwise it SHALL ask which channel to use when no default is set.

#### Scenario: Explicit SMS request uses send_sms
- **WHEN** the user says «отправь СМС …» / “send an SMS …”
- **THEN** the model is instructed to call `send_sms` without asking for another channel

### Requirement: Tool calls from on-device models
`AgentOrchestrator` SHALL accept `ToolCall` objects produced by `OnDeviceToolCallParser` the same way as native OpenAI `tool_calls`, so on-device models can invoke safe and sensitive tools (`open_app`, `set_alarm`, system APIs, etc.) subject to existing confirmation rules.

#### Scenario: Local model requests open_app
- **WHEN** the active LLM is the on-device provider and the model emits a valid `<tool_call>` for `open_app`
- **THEN** the orchestrator executes `open_app` through the tool registry like a cloud tool call

#### Scenario: Sensitive tools still gated
- **WHEN** an on-device model emits a sensitive tool call
- **THEN** `ConfirmationGuard` still requires explicit confirmation before execution

### Requirement: ui_action Scroll Without Node Picks Scrollable Container
When `ui_action` scroll / scroll_down / scroll_up (or equivalent direction) omits
`node`, the tool MUST NOT return `error: node required`. It MUST pick a vertical
scroll target via scroll-target policy (innermost list; no horizontal pagers/tabs)
and scroll directionally. Missing vertical targets MAY fail clearly. Tab/page
changes after scroll MUST revert, exclude that node, and bounded-retry.

#### Scenario: scroll without node on a list screen
- **WHEN** the agent calls `ui_action` with `action=scroll` and no `node` on a
  screen that has a vertical list inside a tab pager
- **THEN** Vox scrolls the vertical list (not the pager) and returns a
  human-readable success (or a scroll failure if none/unavailable)

#### Scenario: scroll without node does not switch Clock tabs
- **WHEN** Xiaomi / HyperOS Clock (`com.android.deskclock`) shows the Alarm tab
  with a ViewPager and an alarm RecyclerView, and the agent scrolls down without
  `node`
- **THEN** the Alarm tab remains selected and the alarm list scrolls

### Requirement: Prompt Requires Row Match For List Toggles
The agent system prompt (RU and EN) SHALL instruct the model that before tapping
a list switch/button it MUST match `"row"` and vertical bounds `top..bottom`,
prefer `set_toggle` / `ensure_checked` with desired `checked` for Switch /
SlidingButton / CompoundButton, and after the action MUST verify the intended
row state (e.g. alarm `16:30` Off/Выключено). Blind click toggles on checkable
nodes are discouraged.

#### Scenario: Prompt mentions row verification
- **WHEN** the agent system prompt is built for RU or EN
- **THEN** it mentions the `row` field (and bounds) for list controls and post-tap
  verification (including `set_toggle` / `verified`)

#### Scenario: Prompt prefers idempotent set_toggle
- **WHEN** the agent system prompt is built for RU or EN
- **THEN** it prefers `set_toggle` / `ensure_checked` over blind Switch clicks

### Requirement: Tool Fallback And Chat Never Expose Raw Step Glue
When the ReAct loop falls back to tool outputs (empty model content) or when assistant text is stored in chat memory, the system MUST NOT present a raw concatenation of tool step phrases and technical errors (e.g. `error: node required`, «Прокручиваю экран», «Нажимаю …»). It MUST emit a short localized human summary instead.

#### Scenario: Fallback after open_app + failed scroll + clicks
- **WHEN** tool outputs include `Открыто: Часы`, `error: node required`, and step speech like «Прокручиваю экран» / «Нажимаю Включено» and the model returns empty content
- **THEN** `assistantText` and the stored chat turn do not contain `error: node required` or the raw step glue; they contain a human localized summary

### Requirement: Never Toggle Non-Matching Rows Or Unverified Destructive Sheets
RU/EN system prompts SHALL forbid toggling any list row whose `"row"` is not the user-requested target, and SHALL require verifying destructive sheets («Отключен насовсем» / permanent-disable) or else Back/Cancel + `read_screen`.

#### Scenario: Prompt forbids wrong-row toggles
- **WHEN** the default RU or EN system prompt is built
- **THEN** it states that non-matching `"row"` must not be toggled

#### Scenario: Prompt mentions permanent-disable sheet caution
- **WHEN** the default RU or EN system prompt is built
- **THEN** it mentions verifying permanent-disable confirmations against the requested item

### Requirement: Successful call_contact Terminates ReAct
A successful `call_contact` (`ToolResult.Ok` after `ACTION_CALL` / `ACTION_DIAL`) SHALL end the ReAct turn immediately with the tool confirmation text and SHALL NOT start another LLM completion. `ToolResult.Err` SHALL NOT be terminal.

#### Scenario: Successful call ends the loop
- **WHEN** the LLM calls `call_contact` and the tool returns Ok (e.g. `Звоню: Жена (+7964…).`)
- **THEN** the turn's `assistantText` is that confirmation, `toolsUsed` contains `call_contact`, and no further LLM request is made in the same turn

#### Scenario: Failed call is not terminal
- **WHEN** `call_contact` returns Err (permission missing, contact not found, dial failed)
- **THEN** the orchestrator feeds the tool error back into history and continues the ReAct loop so the LLM can answer the user

#### Scenario: Handoff flags for the voice session
- **WHEN** a successful `call_contact` terminates the turn
- **THEN** `TurnResult` signals a voice-call handoff so the session can skip post-turn TTS, complete the action plan, hide the action overlay, and dismiss the assistant overlay

### Requirement: Strip Orphaned User Turns From LLM Context
When building the LLM conversation window from stored chat turns, the system SHALL omit any prior `user` turn that is not followed by a subsequent `assistant` turn. Completed `user → assistant` pairs MAY be included. The current user request is added separately by the orchestrator and SHALL be the only unanswered `user` message in the prompt. Full chat UI history MUST remain unchanged.

#### Scenario: Orphaned call request does not leak into alarm turn
- **WHEN** stored history ends with `user: Позвони моей жене` with no assistant reply, and the user later asks «Поставь будильник на 20:23»
- **THEN** `recentMessagesForLlm` does not include «Позвони моей жене», and the LLM seed contains only safe prior pairs (if any) before the current alarm request is appended

#### Scenario: Multiple consecutive orphans are all stripped
- **WHEN** stored history contains several consecutive unanswered `user` turns before the current request
- **THEN** none of those orphaned `user` turns are sent to the LLM

### Requirement: Session Recency Window For LLM Context
LLM context construction SHALL exclude turns from a stale prior session. If the gap between «now» (current request time) and the newest prior turn exceeds 15 minutes, OR a gap between consecutive prior turns exceeds 15 minutes, turns before that gap MUST NOT be included in the LLM window. Multi-turn follow-ups within 15 minutes MUST remain available as context. The Chat UI and memory dump SHALL still show the full stored history.

#### Scenario: Hours-old completed session is excluded
- **WHEN** the last stored turns are more than 15 minutes older than the current request (even if they form complete user/assistant pairs)
- **THEN** `recentMessagesForLlm` returns an empty prior window (current request still added by the orchestrator)

#### Scenario: Fresh follow-up stays in context
- **WHEN** a completed `user → assistant` pair occurred less than 15 minutes ago
- **THEN** that pair is included in the LLM context for the next request

### Requirement: Cancelled Or Failed Turns Do Not Poison Later Sessions
When a user turn is cancelled, timed out, aborted, or otherwise ends without a normal assistant reply, the system SHALL record a short assistant marker (e.g. cancelled/interrupted) OR otherwise ensure the unanswered `user` is not re-fed on the next turn. Read-time orphan stripping remains the safety net for legacy `chat_history.json` files.

#### Scenario: Cancelled call does not trigger on next command
- **WHEN** «Позвони моей жене» is cancelled before an assistant reply and the user later asks to set an alarm
- **THEN** the next LLM seed does not treat the cancelled call as an open request to execute

### Requirement: Execute Only The Latest User Message
The agent system prompt (RU and EN) SHALL instruct the model to execute only the user's latest/current message, treat earlier turns as background context, and NEVER re-execute or finish old action requests (calls, SMS, messages, alarms, deletions, etc.) from prior turns.

#### Scenario: Prompt forbids finishing stale actions
- **WHEN** the agent system prompt is built
- **THEN** it contains an explicit rule to act only on the latest user message and not resume old tool actions from history

### Requirement: Explicit Goal And Completion Criteria
For multi-step device-action turns the agent SHALL maintain a structured progress state (goal, completion criteria, concise done/remaining steps) via `update_progress` / `TaskProgressTracker`, and the system prompt SHALL expose only the current compact progress block so the model knows what remains to verify.

#### Scenario: Progress appears in prompt
- **WHEN** the agent calls `update_progress` with a goal and completion criteria
- **THEN** subsequent LLM requests in that turn include a concise progress block with that goal and criteria

### Requirement: Stale Screen Snapshot Compaction
Whenever a new `read_screen` tool result is appended in the ReAct loop, the orchestrator SHALL replace every earlier `read_screen` tool message content in that turn’s history with a one-line stale placeholder, keeping ONLY the latest snapshot verbatim.

#### Scenario: Only latest read_screen stays full
- **WHEN** the agent calls `read_screen` three times in one turn
- **THEN** the first two tool messages are one-line stale summaries and the third retains the full snapshot

### Requirement: Hundred Step Budget With Continuation
The default ReAct step budget SHALL be 100 (overridable in tests). Reaching the budget without verified completion SHALL NOT record ActionMemory success and SHALL NOT mark the plan task COMPLETED; the assistant SHALL ask the user (RU/EN) whether to continue for another 100 steps and SHALL resume with +100 only on an affirmative reply.

#### Scenario: Exhaustion asks to continue
- **WHEN** the loop hits the step limit without a final completion
- **THEN** ActionMemory is not saved as success, the reply asks to continue +100, and a «да» / «continue» reply extends the budget and resumes

#### Scenario: Decline clears continuation
- **WHEN** the user declines or sends an unrelated new request after a budget prompt
- **THEN** pending continuation state is cleared and the new request is handled normally

### Requirement: Stall Detector Stops Loops Honestly
`StallDetector` SHALL stop the ReAct loop early when the same tool call (name + normalized args) repeats 3 times in a row, OR when 4 consecutive `ui_action` steps leave the screen fingerprint unchanged / keep failing. The turn SHALL NOT save ActionMemory success; the final reply SHALL state that the goal was not completed, which step stalled, and a likely cause.

#### Scenario: Three identical calls stop early
- **WHEN** the agent issues the identical tool call three times consecutively
- **THEN** the loop stops before burning the full budget, ActionMemory is not saved as success, and the reply reports failure with a likely cause

### Requirement: Native Compose Email Tool
The registry SHALL expose safe `compose_email(to, subject?, body?)` that launches `Intent.ACTION_SENDTO` with a `mailto:` URI, `EXTRA_EMAIL`, optional subject/body extras, `FLAG_ACTIVITY_NEW_TASK`, targeting the configured mail default package when resolvable.

#### Scenario: compose_email builds mailto intent
- **WHEN** `compose_email` is called with to/subject/body and a mail default package
- **THEN** the launched intent is `ACTION_SENDTO` `mailto:` with the extras and preferred package when resolvable

### Requirement: Screen-First Follow-Ups And Mail Preference
System prompts (RU+EN) SHALL prefer `compose_email` for composing/sending email, and SHALL require `read_screen` first for on-screen follow-ups («отправь», «нажми Отправить», «продолжи») without re-launching `open_app` when that app is already visible.

#### Scenario: Prompt prefers compose_email and screen-first follow-up
- **WHEN** the RU or EN system prompt is built
- **THEN** it instructs preferring `compose_email` for mail and calling `read_screen` first for follow-ups on the current screen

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

### Requirement: Inject Up-To-Date App UI Map Into Prompt
When the agent targets or observes a package that has an **up-to-date** `AppUiMap` (`currentVersionCode == appVersionCode`), the system SHALL inject that map’s compact `promptSummary` into the ReAct system prompt so the agent knows screens, tabs, and key button names. Outdated maps SHALL NOT be injected; the prompt MAY include a one-line hint that the app updated and the cached UI map was invalidated.

#### Scenario: Up-to-date map is injected
- **WHEN** the foreground or target package has a stored map whose `appVersionCode` matches the installed version
- **THEN** `buildSystemPrompt` includes that map’s `promptSummary`

#### Scenario: Outdated map is skipped
- **WHEN** the stored map’s `appVersionCode` differs from the installed version
- **THEN** the map’s `promptSummary` is omitted from the system prompt

### Requirement: Fresh Time And Weather Tool Calls
For time questions the agent SHALL call `get_current_time` (not reuse times from chat history). For weather questions the agent SHALL call `get_weather`. If the model claims those tools are missing or answers from stale history with `tools=[]`, the orchestrator SHALL corrective-retry with a tool reminder.

#### Scenario: Time question ignores history clock
- **WHEN** the user asks «который час» and history contains an older «Сейчас 11:38»
- **THEN** the turn refreshes prompt time and obtains a real `get_current_time` tool call (via model or corrective retry)

#### Scenario: Weather missing-tool claim retries
- **WHEN** the model replies that it has no weather tool with `tools=[]` on a weather question
- **THEN** the orchestrator issues a `get_weather` reminder and retries

### Requirement: Unexpected Window Recovery Guidance
The ReAct system prompt SHALL instruct the model: when a tool or `ui_action` reports an unexpected window, blocking dialog, or structured screen-context failure, first inspect with `read_screen`, try closing via `ui_action` `navigate_back` / click «Закрыть»/«Отмена»/«Назад», or relaunch with `open_app`, and only then tell the user about the failure.

#### Scenario: Prompt mentions navigate_back before user-facing error
- **WHEN** the orchestrator builds the system prompt
- **THEN** it contains guidance to use `read_screen`, `navigate_back` / dismiss, or `open_app` before reporting an unexpected-window failure to the user

### Requirement: ui_action Navigate Back
`ui_action` SHALL accept action `navigate_back` (alias `back`) and perform `GLOBAL_ACTION_BACK` through the accessibility service when available.

#### Scenario: navigate_back executes without confirmation
- **WHEN** the LLM calls `ui_action` with `action=navigate_back`
- **THEN** the tool runs immediately (SAFE) and attempts a global Back

### Requirement: Destructive Tools Require Confirmation
Destructive tools that delete user data (e.g. `forget_fact`) SHALL enter a pending confirmation state and SHALL execute only after an explicit confirm utterance/action. Incomplete or failed Telegram sends SHALL remain honest (no false «Готово:» / «Сообщение отправлено»).

#### Scenario: forget_fact awaits confirmation
- **WHEN** the LLM calls `forget_fact`
- **THEN** the turn awaits confirmation, and only after «подтверждаю» (or equivalent) the delete runs

#### Scenario: Incomplete send is honest
- **WHEN** `send_telegram_message` reports Telegram was only opened / send not confirmed
- **THEN** the assistant reply does not prefix a false «Готово:» / «Сообщение отправлено»

### Requirement: Explicit Telegram Send Without Confirmation
`send_telegram_message` SHALL be SAFE and execute immediately when the agent calls it. The confirmation gate MUST NOT block an explicit Telegram send. When the user asks to send a message without naming a channel (Telegram / SMS / email), the agent SHALL ask which channel to use instead of silently guessing.

#### Scenario: Explicit Telegram send runs without confirmation
- **WHEN** the user says «отправь маме в Telegram …» and the LLM calls `send_telegram_message`
- **THEN** the tool runs in the same turn and `awaitingConfirmation` is false

#### Scenario: Unspecified channel asks before tooling
- **WHEN** the user says «отправь маме сообщение …» without naming Telegram / SMS / email
- **THEN** the system prompt directs the model to briefly ask which channel to use rather than calling a send tool silently

### Requirement: User-Facing Speech Omits Screen Failure Dumps
Structured `ScreenFailureContext` blocks SHALL be available to the LLM / logs for the next ReAct step, but SHALL NEVER be spoken via TTS as the primary user-facing utterance. The TTS / overlay reply SHALL use a short human phrase. The system prompt SHALL instruct the model to speak screen nodes only when the user explicitly asked to read the screen.

#### Scenario: Exhausted recovery is sanitized for TTS
- **WHEN** a tool error contains `Контекст экрана: pkg=…; узлы=[…]`
- **THEN** the spoken text for the user does not include `pkg=`, `узлы=[`, or `recovery=[`

### Requirement: open_url tool uses Vox browser default
The agent SHALL expose a SAFE `open_url` tool that opens an `http`/`https` URL via `Intent.ACTION_VIEW` (with `CATEGORY_BROWSABLE` when appropriate). When a Vox browser default package is set and still installed, the launcher SHALL set `intent.setPackage(defaultBrowserPkg)`; if that package cannot resolve the URL or is unset/uninstalled, the tool SHALL fall back to the system default handler without failing solely because the preferred package is missing.

#### Scenario: open_url targets configured Chrome
- **WHEN** browser default is `com.android.chrome` and the user asks to open `https://example.com`
- **THEN** the launched intent uses package `com.android.chrome` for that URL

#### Scenario: open_url falls back when preferred uninstalled
- **WHEN** browser default package is stored but not installed
- **THEN** `open_url` opens the URL with the system resolver (no forced package) instead of failing only for that reason

#### Scenario: open_url rejects blank url
- **WHEN** `open_url` is called without a usable URL
- **THEN** the tool returns an error and does not start an activity

### Requirement: Native offline Vox task tools
When Tasks default is Vox (or the user targets built-in tasks), the agent SHALL use `vox_tasks_create|list|update|delete|projects|share` against local SQLite without UI automation or MCP.

#### Scenario: Create task offline by voice
- **WHEN** the user says to add a task and Tasks default is Vox
- **THEN** the agent calls `vox_tasks_create` and the task appears in the local store

#### Scenario: Delete requires spoken confirmation
- **WHEN** the model calls `vox_tasks_delete`
- **THEN** ConfirmationGuard awaits user confirmation before executing the delete

#### Scenario: Project delete requires confirmation
- **WHEN** the model calls `vox_tasks_projects` with `action=delete`
- **THEN** ConfirmationGuard awaits confirmation before deleting the project

#### Scenario: Prompts prefer vox_tasks when default is Vox
- **WHEN** system prompts are built and Tasks default is Vox
- **THEN** RU and EN prompts instruct the model to use `vox_tasks_*` offline instead of opening an external task app for ordinary task CRUD

#### Scenario: Share opens send sheet without fake delivery
- **WHEN** `vox_tasks_share` formats and shares task text
- **THEN** the tool opens messenger/mail/`ACTION_SEND` and MUST NOT claim the message was delivered

### Requirement: Native offline Vox notes tools with voice cursor
When Notes default is Vox (or the user targets built-in notes), the agent SHALL use `vox_notes_create|list|open|read|navigate|search|edit|delete|notebooks|share` against local SQLite without UI automation or MCP. A per-session voice cursor SHALL track the active note and current paragraph/fragment index for read/navigate/edit flows.

#### Scenario: Create note offline by voice
- **WHEN** the user says to create a note and Notes default is Vox
- **THEN** the agent calls `vox_notes_create` and the note appears in the local store as the active voice note

#### Scenario: Read and navigate fragments
- **WHEN** the user asks to read the next paragraph
- **THEN** the agent calls `vox_notes_read` or `vox_notes_navigate` and the voice cursor advances

#### Scenario: Surgical edit at paragraph
- **WHEN** the user asks to replace paragraph 2
- **THEN** the agent calls `vox_notes_edit` with `replace_paragraph` and only that paragraph changes

#### Scenario: Delete requires spoken confirmation
- **WHEN** the model calls `vox_notes_delete`
- **THEN** ConfirmationGuard awaits user confirmation before executing the delete

#### Scenario: Notebook delete requires confirmation
- **WHEN** the model calls `vox_notes_notebooks` with `action=delete`
- **THEN** ConfirmationGuard awaits confirmation before deleting the notebook

#### Scenario: Prompts prefer vox_notes when default is Vox
- **WHEN** system prompts are built and Notes default is Vox
- **THEN** RU and EN prompts instruct the model to use `vox_notes_*` offline instead of opening an external notes app or using MCP for ordinary note CRUD

#### Scenario: Preserve original punctuation on request
- **WHEN** `preserve_original_text` is true or the user asks to keep exact wording/punctuation
- **THEN** RU/EN prompts instruct the model to store dictated text verbatim without rewriting spelling or punctuation

#### Scenario: Ask permission before spelling fixes
- **WHEN** the user asks to check or fix spelling/punctuation/grammar
- **THEN** RU/EN prompts instruct the model to propose the corrected text and ask for permission before applying the edit

#### Scenario: Share opens send sheet without fake delivery
- **WHEN** `vox_notes_share` exports a `.txt` file or plain text
- **THEN** the tool opens messenger/mail/`ACTION_SEND` and MUST NOT claim the message was delivered

### Requirement: Post-Action Settled Screen And Delivery Verdict
SAFE tools `ui_action`, `open_app`, and `open_url` SHALL return `outcome` (`sent` | `not_sent` | `unknown`), `window_changed`, `app_changed`, and — when `settle` ≠ `none` and not paused — a compact distilled `screen` (same format as `read_screen`, skipping Vox overlay). Optional `settle`: `normal` (default), `fast`, `none`.

#### Scenario: Click returns settled screen without extra read_screen
- **WHEN** `ui_action` click finds the node and dispatches the gesture
- **THEN** the result includes `outcome=sent`, change flags, and settled `screen`

#### Scenario: Missing target is not_sent
- **WHEN** `ui_action` targets a missing node/selector and no coordinate fallback applies
- **THEN** `outcome` is `not_sent` and no false success is claimed

#### Scenario: Ambiguous fallback is unknown
- **WHEN** the action path is ambiguous (e.g. unclear dispatch result)
- **THEN** `outcome` is `unknown`

#### Scenario: open_app reports app_changed
- **WHEN** `open_app` launches another package and settle completes
- **THEN** the result includes `app_changed` and settled `screen` when settle ≠ `none`

#### Scenario: open_url includes verdict fields
- **WHEN** `open_url` completes with settle ≠ `none`
- **THEN** the result includes `outcome`, change flags, and settled `screen`

### Requirement: ui_action Accepts Structured Selector
`ui_action` SHALL accept either existing `node` / `node_id` OR a semantic `selector` (nested object or flat fields) with full backward compatibility. The JSON schema MUST document selector fields.

#### Scenario: Selector click without node id
- **WHEN** the LLM calls `ui_action` with `action=click` and `selector.text_contains="Отправить"` (no `node`)
- **THEN** the tool resolves a matching distilled node and attempts the click

#### Scenario: Flat selector fields
- **WHEN** the LLM passes flat `text_contains` / `resource_id` without a nested `selector` object
- **THEN** the tool builds an equivalent selector and resolves the node

#### Scenario: Legacy node id still works
- **WHEN** the LLM calls `ui_action` with `action=click` and `node=27`
- **THEN** behavior matches the existing rematch / bounds-strict click path

### Requirement: ui_action scroll_until_text
`ui_action` SHALL support `action=scroll_until_text` (alias `scroll_until`) with target via `text` / `text_contains` / `selector`, `direction` (`down` default | `up`), and `max_scrolls` (default 5, clamped 1..10). Results include `outcome`, `matched`, `scrolls_performed`, optional `matched_node_id`, change flags, and settled `screen`.

#### Scenario: Match after scrolls
- **WHEN** the target appears after two settled scrolls
- **THEN** the result has `matched=true`, `scrolls_performed=2`, and includes the settled screen

#### Scenario: Already on screen
- **WHEN** the target is visible before any scroll
- **THEN** `scrolls_performed=0` and `matched=true`

### Requirement: wait_for Tool
The registry SHALL include SAFE `wait_for` with optional `package_name`, selector fields (`text` / `text_contains` / `content_desc` / `resource_id`), and `timeout_ms` (default 5000, clamped 500..10000). It polls ≈200–250ms and exits immediately on match, timeout, pause, or cancel. Return: `{ matched, elapsed_ms, package_name, matched_node_id?, screen }`.

#### Scenario: Delayed match
- **WHEN** the target text appears after ~600ms within timeout
- **THEN** `wait_for` returns `matched=true` with elapsed_ms near appearance and a compact `screen`

#### Scenario: Package match
- **WHEN** `package_name` is set and that package becomes foreground
- **THEN** `matched=true` even without a node selector

#### Scenario: Timeout
- **WHEN** the target never appears before timeout
- **THEN** `matched=false` and the latest `screen` is still returned

#### Scenario: Pause aborts wait_for
- **WHEN** the user pauses during `wait_for`
- **THEN** the tool exits immediately without waiting for the remaining timeout

### Requirement: Compact Embedded Screens From Navigation Tools
`ScreenHistoryCompactor` / `AgentOrchestrator` SHALL compact older embedded `screen` payloads inside prior `ui_action`, `wait_for`, `open_app`, and `open_url` results like stale `read_screen` snapshots, keeping only the latest full screen among these sources.

#### Scenario: Prior ui_action screen becomes stale
- **WHEN** history contains an earlier `ui_action` result with a full `screen` and a newer navigation-tool or `read_screen` screen
- **THEN** the earlier embedded screen is replaced by a one-line stale placeholder

#### Scenario: wait_for screen is compacted
- **WHEN** an older `wait_for` result embeds a full `screen` and a newer one arrives
- **THEN** the older embedded screen is compacted

### Requirement: Prompt Prefers Settled Screen Wait And Selectors
RU and EN system prompts SHALL tell the model that navigation tools already return settled `screen` + verdict flags (avoid redundant immediate `read_screen`), prefer `wait_for` for loads/dialogs/launches, use `selector` when ids may shift, and use `scroll_until_text` for lists. `StallDetector`, `ConfirmationGuard`, and `AppNavigationRecovery` MUST stay compatible (`wait_for` is stall-exempt for identical-call streaks).

#### Scenario: Prompt mentions wait_for and selectors
- **WHEN** the agent system prompt is built for RU or EN
- **THEN** it mentions settled post-action screens, `wait_for`, semantic selectors, and `scroll_until_text`

#### Scenario: wait_for does not trip identical-call stall alone
- **WHEN** the model calls `wait_for` repeatedly while observing
- **THEN** `StallDetector` does not treat it as an identical-call stall (observation-exempt)

### Requirement: Deterministic local time answers
Pure time/date questions (e.g. «который час», «сколько сейчас времени», «what time is it») SHALL be answered via the local `get_current_time` tool (or an equivalent local clock formatter) without waiting on a cloud or on-device LLM completion. Alarm/timer setup requests MUST continue to use `set_alarm` / `set_timer` and MUST NOT take this fast path. The system prompt MAY still inject a fresh «Сейчас: …» clock line on other turns.

#### Scenario: Time question answers in under one second locally
- **WHEN** the user asks «Сколько сейчас времени» (or an equivalent pure time/date question)
- **THEN** the orchestrator returns a natural-language local time answer from `get_current_time` / `CurrentTimeFormatter` without requiring a successful `llm.complete` call

#### Scenario: Alarm request is not short-circuited
- **WHEN** the user asks to set an alarm or timer
- **THEN** the time fast-path is not used and the normal tool path (`set_alarm` / `set_timer`) remains available

### Requirement: Never surface raw tool-result JSON as the final reply
The agent MUST NOT save or speak raw tool-result JSON (including post-action payloads with `"message"` / `"screen"`, bare `[]`, or concatenations like `{"message":"Открыл…","screen":[]} []`) as the final assistant message. When the LLM returns empty or JSON-only content after tools, the orchestrator MUST emit a concise human-readable explanation (preferring the payload `message` field) or a safe done/failure phrase — never the raw JSON.

#### Scenario: Empty LLM after open_url + empty read_screen
- **WHEN** tools produced `{"message":"Открыл …","screen":[]}` and `[]` and the next LLM content is blank or echoes that JSON
- **THEN** `assistantText` is a human sentence (e.g. the open message or a clear A11y/unavailable explanation) and MUST NOT contain raw `"screen"` JSON dumps or a bare `[]`

#### Scenario: Chat history stays clean
- **WHEN** such a turn is persisted to chat memory
- **THEN** the stored assistant text does not contain the raw tool-result JSON object

### Requirement: Successful local time fast-path is a clean turn
A pure time/date question answered via the local `get_current_time` / clock fast-path with a non-empty natural-language answer and `error == null` SHALL be treated as a successful agent turn. The turn MUST NOT be classified as incomplete solely because ActionMemory recipe persistence is skipped (no UI steps).

#### Scenario: Time answer is not agent_error
- **WHEN** the user asks «Скажи сколько сейчас времени» (or an equivalent pure time/date question) and the fast-path returns a local answer
- **THEN** session completion policy marks the turn successful (no `ActionStep` `FAILED` / `agent_error` solely from that path)

### Requirement: Timestamp-Aware Goal Verification Across Tools
Post-action goal verification for messengers, email, tasks, and notes SHALL correlate the latest matching item with `taskStartedAt` / `sendStartedAt` via shared `GoalTimestampVerifier`. Stale matches MUST NOT confirm success.

#### Scenario: Structured task/note freshness
- **WHEN** a Vox Task or Note is created/updated with `createdAtMs`/`updatedAtMs` inside `[taskStartedAtMs - 60s .. nowMs + 60s]`
- **THEN** `structuredItemWithinTaskWindow` returns true, and an item two minutes before `taskStartedAt` returns false

#### Scenario: Minute-boundary UI clock
- **WHEN** `taskStartedAt` is 18:29:58 and the latest matching UI item shows `18:30`
- **THEN** the cue matches the task window (minute-display slack)

#### Scenario: UI relative and date cues
- **WHEN** the latest matching item shows «только что» / `just now` or a date header plus `HH:mm`
- **THEN** the verifier parses the cue and accepts only times inside the task window

### Requirement: Scroll Tool Copy Mentions Vertical List Target
Tool descriptions and system prompts (RU and EN) SHALL describe scroll-without-node
as selecting a **vertical list/scroll container** (not merely the largest
scrollable area), and SHALL NOT instruct the model that the largest scrollable
node is always used.

#### Scenario: Prompt and tool schema
- **WHEN** the agent reads `ui_action` description / system prompt scroll guidance
- **THEN** the text refers to a vertical list/scroll target, not “largest
  scrollable” alone

### Requirement: Alarm List Goal Verification Before Success
For alarm goals (set/enable/disable/cancel HH:MM), before claiming COMPLETED the
system MUST verify the Clock Alarm list shows the target row with the expected
`checked` state, opening and scrolling the list when needed. On failure it MUST
either fix once via `set_toggle` or report an honest partial. Spoken success MUST
come from verified state.

#### Scenario: Exists and ON passes
- **WHEN** the goal is enable/set `13:30` and the list shows that row `checked=true`
- **THEN** verification passes and success speech may claim the alarm is on

#### Scenario: Exists but OFF fails honestly
- **WHEN** the goal is enable/set `13:30` and the list shows that row `checked=false`
- **THEN** verification fails, COMPLETED MUST NOT be claimed as full success, and
  speech states the alarm exists but is off (or a single `set_toggle` retry is
  attempted first)

#### Scenario: Missing row fails
- **WHEN** no row containing `13:30` is found after bounded scroll
- **THEN** verification fails with an honest missing-alarm message

### Requirement: Cancel Alarm Means Switch Off
«Отмени будильник» / «отмени этот будильник» SHALL mean turn the alarm switch
OFF. It MUST NOT delete the alarm. Deleting anything continues to require the
sensitive confirmation gate. «Этот будильник» SHOULD resolve to the alarm set by
the previous task when no explicit time is given.

#### Scenario: Cancel previous 14:32
- **WHEN** the prior task set `14:32` and the user says «отмени этот будильник»
- **THEN** the agent targets the `14:32` row with desired `checked=false` and
  does not open a delete confirmation unless the user asked to delete

### Requirement: Reuse Existing One-Off Alarm
When `set_alarm` runs while the Clock alarm list shows an identical one-off
alarm, the tool SHALL enable that alarm with the idempotent toggle instead of
creating a duplicate.

#### Scenario: Duplicate 13:30 avoided
- **WHEN** `set_alarm` is called for 13:30 and a one-off 13:30 row is visible
- **THEN** that row is switched on and no new alarm intent is launched

### Requirement: Clock Alarm Tool Guidance
Agent tool hints and system prompts (RU and EN) SHALL instruct: enable an
existing matching one-off via `set_toggle`; create via FAB / `set_alarm` only
when absent; never blindly click Switch; never claim success without list
verification.

#### Scenario: Existing 13:30 one-off
- **WHEN** the list already has a one-off `13:30` alarm that is OFF
- **THEN** guidance prefers `set_toggle checked=true` on that row over creating a
  duplicate via FAB / `set_alarm`

### Requirement: Unambiguous voice consent

Vox SHALL accept only explicit assent to a pending action and keep mixed or unclear replies from authorizing it.

#### Scenario: Deletion is pending and the user says «нет, не делай», «не подтверждаю» or “do not confirm”
- **WHEN** deletion is pending and the user says «нет, не делай», «не подтверждаю» or “do not confirm”
- **THEN** no tool runs and a clear refusal drops the pending request

#### Scenario: The user says «да, конечно» twice for one pending deletion
- **WHEN** the user says «да, конечно» twice for one pending deletion
- **THEN** only the first reply authorizes that deletion and a later reply cannot repeat it

#### Scenario: Mixed or qualified reply
- **WHEN** voice or typed input says «да, не надо», «да, только не удаляй» or “yes, do not confirm”
- **THEN** Vox runs no tool and repeats the pending summary for clarification

#### Scenario: Polite refusal
- **WHEN** the user says “no”, “no thanks” or «пожалуйста, отмена»
- **THEN** Vox drops the request and a later affirmative cannot revive it

#### Scenario: Racing replies
- **WHEN** two replies target the same pending action concurrently
- **THEN** at most one reply can authorize execution and neither can approve a replacement request

#### Scenario: Explicit session end
- **WHEN** the user dismisses the assistant or presses Stop while a request is pending
- **THEN** the request and its UI prompt are cleared and delayed speech cannot approve it in a subsequent session

#### Scenario: Ordinary turn
- **WHEN** no action is pending and the user says «Выполни поиск в Telegram»
- **THEN** the command follows ordinary task tracking and history handling

### Requirement: Explicit turn outcomes

Vox SHALL use a single explicit outcome to drive Plan completion, overlay feedback and successful recipe recording.

#### Scenario: A confirmed tool returns an error or its goal cannot be verified
- **WHEN** a confirmed tool returns an error or its goal cannot be verified
- **THEN** the run remains recoverable, no completion is announced and no successful recipe is saved

#### Scenario: The user rejects a pending action
- **WHEN** the user rejects a pending action
- **THEN** the turn reports cancellation and neither executes the tool nor marks its Plan entry completed

#### Scenario: A failed action is not cleared by a later passive or unrelated tool
- **WHEN** an action fails or its goal is unverified and a later `read_screen`, `update_progress`, wait, or unrelated successful tool runs in the same turn
- **THEN** the turn is not Completed, Plan is not marked completed and no successful recipe is saved

#### Scenario: Failures are keyed by action identity
- **WHEN** `send_telegram_message` to one recipient fails and the same tool later succeeds for a different recipient, or a failed tap target is followed by an unrelated successful tap
- **THEN** the first failure stays unresolved and the turn is not Completed

#### Scenario: Same-action retry or verified recovery may complete
- **WHEN** the same action identity later succeeds (including a rephrased retry to the same recipient or the same UI target reached by another node), or a verified goal clears a screen handoff
- **THEN** the turn MAY be Completed only if no other unresolved failure remains

#### Scenario: Passive tools clear only their own failure
- **WHEN** a transient `read_screen` or `wait_for` error is followed by a successful call of the same tool, or a wait times out but the primary goal is later verified
- **THEN** that observation failure does not keep the turn from Completing; a requested answer such as weather that never succeeds still fails

#### Scenario: Screen handoff needs goal evidence
- **WHEN** a tool returns a deliberate screen handoff such as «продолжи через ui_action» and later UI steps run
- **THEN** the turn Completes only when structured `GoalAchieved` evidence arrives for the same identity (for Telegram: recipient verified by the gate, Send through the guarded path, send confirmed) without a second `send_telegram_message` adapter call; an arbitrary `ui_action` success alone is not enough

#### Scenario: UI node ids resolve to stable element identity
- **WHEN** a `ui_action` miss uses a distilled `node` id and a later successful tap targets the same element under a new id
- **THEN** both calls share the same action identity derived from the screen snapshot (label / resource id / role), and an intermediate miss may settle when the turn's goal is verified without an unrelated tap clearing it

#### Scenario: State-changing tools keep per-target identity
- **WHEN** a state-changing tool such as `send_sms` fails for one recipient and later succeeds for another, or a new state-changing tool is registered
- **THEN** failures stay keyed by normalized schema parameters (or an args fingerprint), never the bare tool name, and a regression test fails if a new state-changing tool has no identity rule

#### Scenario: Resume after unconfirmed send does not blind-resend
- **WHEN** an unconfirmed Telegram send (adapter or guarded UI Send without confirm) leaves the Plan entry PAUSED and the user resumes (Plan UI or «продолжи») with a scripted second `send_telegram_message` or guarded Send click for the same chat and text
- **THEN** the send is blocked until the target chat is open per recipient verification with the text absent (unlock), the outgoing message is tied to this send via count growth or timestamp correlation (treated as done), the user is asked when ambiguous or the text is visible but untied (only while resuming that send), or the user explicitly asks to send again; pending sends are keyed by Plan entry id so completing or deleting one does not clear another, and each row's snapshot (including before-count and send start time) survives process restart

#### Scenario: Unconfirmed send evidence rejects stale or unrelated matches
- **WHEN** the target chat shows an old identical label, an incoming identical label, or a longer label that merely contains the pending text, without count growth or timestamp correlation to this send
- **THEN** the guard does not treat it as AlreadySent; on resume it asks the user, and otherwise leaves the send blocked without unlocking a resend

#### Scenario: AskUser does not interrupt unrelated Telegram navigation
- **WHEN** a pending unconfirmed send exists and `read_screen` runs on Telegram while the turn is not resuming that send (chat list, another chat, or a new task)
- **THEN** the normal screen result is returned; AskUser / NeedsClarification is reserved for the resume of that send

#### Scenario: Ordinary success does not erase failed taps
- **WHEN** a `ui_action` miss is followed by a successful `read_screen`, `open_app`, `set_volume`, or `get_current_time`, or a second goal succeeds while the first still has a miss
- **THEN** the turn stays Failed; only evidence for the goal that owned the miss may settle it

#### Scenario: Step-budget continuation keeps unresolved failures
- **WHEN** a turn exhausts its step budget with an unresolved tool failure and the user continues
- **THEN** the continued run still cannot be Completed until that failure is cleared by the same action or a verified recovery

#### Scenario: Continuation re-arms the same Plan entry
- **WHEN** a turn is Exhausted and the user affirms continuation, then the continued turn Completes
- **THEN** the same Plan entry becomes IN_PROGRESS during the continuation and COMPLETED at the end, with no duplicate Plan row

#### Scenario: Declining continuation leaves Plan paused
- **WHEN** the user declines a step-budget continuation
- **THEN** the Plan entry stays PAUSED

#### Scenario: Clarifying question waits for input
- **WHEN** the assistant asks for missing information such as «Кому написать?», or Telegram reports an ambiguous or missing recipient
- **THEN** the turn is NeedsInput, Plan is neither completed nor failed, and the yes/no confirmation prompt is not shown

#### Scenario: Confirmation after pause re-arms the same Plan entry
- **WHEN** a turn is waiting for confirmation, the run is paused or dismissed, and the user then confirms
- **THEN** the same Plan entry becomes IN_PROGRESS and the final outcome can complete it, with no duplicate Plan row

#### Scenario: Ordinary chat question still finishes
- **WHEN** a chat reply ends with a polite question such as «Чем помочь?»
- **THEN** the turn Completes normally

#### Scenario: Voice resume after process restart
- **WHEN** a paused task with an unconfirmed Telegram send is resumed by voice after restart
- **THEN** the adapter and UI Send MUST restore the same protection as a Plan resume and a plain completion reply MUST leave the task paused until verification

#### Scenario: Independent retry authorizations
- **WHEN** two Plan rows have pending sends and the user answers a retry clarification or the screen is checked for one row
- **THEN** only that row MAY be unlocked and unrelated or negated requests MUST NOT authorize a resend

#### Scenario: Queued send after a verified screen read
- **WHEN** a Telegram screen read confirms delivery and the same turn requests the same message for that Plan row and recipient
- **THEN** Vox MUST reuse the verified result without invoking the adapter again

### Requirement: Shared action authorization

Vox SHALL apply the same consent rules across voice, text and resumed actions and bind approval to one immutable action target.

#### Scenario: A project deletion follows explicit app selection
- **WHEN** a project deletion follows explicit app selection
- **THEN** Vox still asks for deletion confirmation and rejects consent for a changed target

#### Scenario: A normal message names a channel or has a configured default
- **WHEN** a normal message names a channel or has a configured default
- **THEN** Vox uses that channel without redundant confirmation while a missing default triggers clarification

### Requirement: Stable tool dispatch contracts

Vox SHALL preserve public tool schemas, authorization, execution budgets and result semantics across independently registered tool groups.

#### Scenario: The same mocked provider requests a sensitive tool before and after extraction
- **WHEN** the same mocked provider requests a sensitive tool before and after extraction
- **THEN** both paths expose the same arguments, prompt once and produce identical verified outcomes

#### Scenario: Two groups register the same tool name
- **WHEN** two groups register the same tool name
- **THEN** assembly fails with the duplicate name before either handler runs
