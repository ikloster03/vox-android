# Proposal: add System APIs settings + remote MCP client

## Why

Vox часто вынужден кликать по UI (Accessibility) для контактов, SMS, календаря и внешних таск-менеджеров вроде Singularity. На Android обычное (не системное) приложение **может** работать без UI: через Content Providers / `SmsManager` / `AudioManager` с runtime-разрешениями и через удалённые HTTP/MCP API. Нужны явные страницы в Настройках для статуса системных API и для подключения MCP-серверов, плюс нативные tools агента с приоритетом «API/MCP вместо кликов».

## What Changes

1. **Системные API (без UI)** — tools: `search_contacts`, `create_contact`, `call_phone`, `get_call_log`, `read_sms`, `send_sms`, `list_calendar_events`, `create_calendar_event`, `delete_calendar_event` (SENSITIVE), `media_control`, `set_volume`; проверка «API включён в настройках + разрешение»; манифест-разрешения с `telephony` optional.
2. **Страница «Системные API»** — список Контакты / Звонки / SMS / Календарь / Медиа / Часы / Accessibility / AppFunctions; статус Working / No permission / Disabled / Unavailable; тумблер; тап запрашивает permission или открывает системные настройки. Тап по AppFunctions открывает отдельную страницу AppFunctions.
3. **MCP** — `McpServerStore` (метаданные в `mcp_servers.json`, токены только в EncryptedSharedPreferences), `McpHttpClient` (Streamable HTTP / JSON-RPC + SSE), динамические tools `mcp_<slug>_<tool>` в реестре агента.
4. **Страница «MCP»** — компактный список + FAB «+», редактор сервера, «Проверить и загрузить инструменты», удаление с подтверждением.
5. **Промпт** — приоритет системного API / MCP / AppFunctions над `ui_action` кликами; диагностика без секретов.
6. **AppFunctions (Android 16+)** — discovery `AppFunctionService`, reflection `AppFunctionManager`, tools `list_app_functions` / `execute_app_function`, queries + `EXECUTE_APP_FUNCTIONS` в манифесте (приложение работает и без этого permission).
7. **Страница «AppFunctions»** — статус поддержки (Android 16+ / AppFunctionManager / права), кнопка «Обновить», компактный список приложений (название + packageName), детали сервиса и функций, пустое состояние EN/RU.

## Capabilities

- `system-apis` (новая) — статусы, тумблеры, permissions, native tools, AppFunctions
- `mcp-client` (новая) — store, HTTP client, динамические tools, UI
- `agent-tools` (MODIFIED) — новые tools, confirmation для delete calendar, приоритет API/MCP/AppFunctions в промпте
- `app-navigation` (MODIFIED) — маршруты `system_apis`, `app_functions`, `mcp_servers`, `mcp_server_edit/{serverId}`

## Impact

`:app` device/data/ui/settings/diagnostics; `:core-agent` tools + prompts + formatter; AndroidManifest permissions; unit-тесты; Release E2E hub destinations (6 → 9). Не мержить без зелёных lint/tests/e2e ×2.
