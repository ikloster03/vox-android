# mcp-client Specification

## Purpose

Remote MCP client configuration in Settings and agent tools that prefer MCP over UI clicks.

## Requirements

### Requirement: MCP Server Metadata And Secret Storage
The system SHALL persist MCP server metadata (`id`, `name`, `url`, `enabled`, `authHeaderName`, `cachedTools`, `lastStatus`, `lastError`, `lastCheckedAt`) in `filesDir/mcp_servers.json` and SHALL store auth tokens only in EncryptedSharedPreferences (or equivalent secure store). Tokens MUST NOT appear in JSON files or diagnostic dumps.

#### Scenario: Token not written to JSON
- **WHEN** a server is saved with an auth token
- **THEN** `mcp_servers.json` contains no token field and the token is readable only from the secure store

### Requirement: Streamable HTTP MCP Client
The system SHALL provide an MCP HTTP client supporting JSON-RPC 2.0 POST (`initialize`, `notifications/initialized`, `tools/list`, `tools/call`), `application/json` and `text/event-stream` responses, optional `Mcp-Session-Id`, custom/Bearer auth headers, and graceful handling of network/401/403/JSON-RPC errors.

#### Scenario: tools/list over JSON
- **WHEN** the client calls `tools/list` on a healthy server
- **THEN** it returns the tool list without throwing

#### Scenario: SSE response parsed
- **WHEN** the server replies with `text/event-stream` carrying a JSON-RPC result event
- **THEN** the client parses the result successfully

### Requirement: Dynamic MCP Tools In Agent Registry
Enabled MCP servers' tools SHALL be registered for the LLM with namespaced names `mcp_<slug>_<toolName>`, original descriptions/schemas preserved, and invocations routed to `tools/call` without logging secrets.

#### Scenario: Enabled server tools appear
- **WHEN** an enabled MCP server has cached tools
- **THEN** those tools appear in the agent registry under namespaced names

### Requirement: MCP Settings UI
Settings SHALL include an MCP servers list (≤2-line compact rows, delete with confirm, FAB add) and a server editor (name, URL, enabled, auth header/token, check-and-load tools).

#### Scenario: Add server via FAB
- **WHEN** the user taps the MCP list FAB
- **THEN** the editor opens for a new server
