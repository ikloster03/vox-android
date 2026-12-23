# Tasks: add-system-api-mcp

## 1. OpenSpec
- [x] proposal.md / tasks.md / deltas `system-apis`, `mcp-client`, `agent-tools`, `app-navigation`
- [x] `openspec validate add-system-api-mcp --strict`

## 2. System APIs domain
- [x] `SystemApiKind` + status model + preferences store (defaults enabled)
- [x] Device bridges: contacts search/create, call_phone / call log, SMS read/send, calendar CRUD, media/volume
- [x] Manifest permissions (+ telephony optional)
- [x] `SystemApiTools` + wire in AssistRuntime / CommandTest with gate messages
- [x] Settings page «Системные API» + hub row + strings EN/RU

## 3. MCP client
- [x] `McpServerStore` (JSON metadata + EncryptedSharedPreferences tokens)
- [x] `McpHttpClient` (initialize, notifications/initialized, tools/list, tools/call; JSON + SSE)
- [x] Dynamic MCP tools into `ToolRegistry` with namespaced names
- [x] Settings list + editor + FAB + delete confirm + strings EN/RU
- [x] Wire store in `VoxApp`

## 4. Agent prompt + diagnostics
- [x] RU/EN system prompt: prefer working System API / MCP tools over UI clicks
- [x] `ToolCallFormatter` for new tools; `delete_calendar_event` SENSITIVE
- [x] Diagnostic dump: System API statuses + MCP host/status/tool counts (no secrets)

## 5. Tests
- [x] System API gate / status / tool invoke with fakes
- [x] McpServerStore secrets never in JSON/dump; McpHttpClient JSON-RPC + SSE + errors
- [x] Dynamic MCP tools + prompt priority assertions
- [x] Strings parity; nav hub destinations 9; Release E2E updates

## 6. Verification
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2

## 7. AppFunctions
- [x] Manifest queries for `AppFunctionService` + `EXECUTE_APP_FUNCTIONS` (usable without grant)
- [x] Catalog / reflection bridge / status (Unavailable / No permission / Working)
- [x] Tools `list_app_functions` and `execute_app_function` + prompt + diagnostics
- [x] Dedicated Settings page AppFunctions + hub item + System APIs row tap
- [x] Strings EN/RU, unit tests, OpenSpec delta updates
