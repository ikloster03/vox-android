# Proposal: add default browser category

## Why

Экран «Приложения по умолчанию» покрывает связь, планирование, медиа и утилиты, но без категории браузера. Пользователи просят открыть сайт, поискать в интернете или просто открыть браузер — Vox должен сразу использовать выбранный Chrome / Vivaldi / Яндекс.Браузер и т.д. без переспроса и без системного chooser’а.

## What Changes

1. **Категория `BROWSER`** (`id = browser`) в `DefaultAppCategory` + секция UI («Связь»), строки RU/EN («Браузер» / «Browser»).
2. **Каталог и манифест** — известные пакеты (Chrome, Vivaldi, Яндекс, Firefox, Opera, Edge, Brave, Samsung Internet, Mi Browser, DuckDuckGo), intent discovery через `ACTION_VIEW` + `CATEGORY_BROWSABLE` + `https`, soft heuristics; `<queries>` для видимости браузеров на Android 11+.
3. **Агент** — блок default-apps и правила промпта RU/EN: при заданном дефолте «браузер» не спрашивать, какой браузер открыть.
4. **`open_url` tool** — SAFE; открывает URL через `ACTION_VIEW` с `intent.setPackage(defaultBrowser)` при установленном дефолте, иначе системный обработчик.

## Capabilities

- `default-apps` (MODIFIED) — категория browser, каталог, queries, UI
- `agent-tools` (MODIFIED) — промпт + `open_url` с targeting дефолтного браузера

## Impact

`:app` data/device/UI/manifest/strings; `:core-agent` tools / prompts / formatter; unit-тесты store/catalog/UrlOpener/prompt. Не мержить без зелёных `lintDebug` / `testDebugUnitTest` / `assembleDebug` и `releaseE2eSmokeTest` ×2.
