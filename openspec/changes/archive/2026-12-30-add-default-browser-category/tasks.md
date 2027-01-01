# Tasks: add-default-browser-category

## 1. OpenSpec
- [x] proposal.md / tasks.md / deltas `default-apps`, `agent-tools`
- [x] `openspec validate add-default-browser-category --strict`

## 2. Domain + catalog + manifest
- [x] `DefaultAppCategory.BROWSER` (+ UI-группа «Связь»); store обратно совместим по id
- [x] `DefaultAppKnownPackages` — известные браузеры + keyword-эвристики
- [x] `InstalledAppsCatalog` — `ACTION_VIEW` + `CATEGORY_BROWSABLE` + `https` (MATCH_ALL где уместно)
- [x] `<queries>`: `ACTION_VIEW` + `CATEGORY_BROWSABLE` + `https`

## 3. Settings UI + i18n
- [x] Строки RU/EN для категории «Браузер» / «Browser»
- [x] Категория видна на экране «Приложения по умолчанию» (секция «Связь»)

## 4. Agent + open_url
- [x] `BuiltinTools.OPEN_URL` + `UrlOpener` (preferred package → fallback system)
- [x] Wiring в `AssistRuntime` через `DefaultAppCategory.BROWSER`
- [x] Правила RU/EN в system prompt + `ToolCallFormatter`
- [x] Тесты formatter / orchestrator на `browser` и `open_url`

## 5. Tests
- [x] Unit: store — BROWSER persist / fromId; count 18
- [x] Unit: catalog — Chrome, Vivaldi, Yandex Browser, Firefox и др.
- [x] Unit: UrlOpener draft/package targeting
- [x] Unit: prompt — browser в блоке и политике

## 6. Verification
- [x] `openspec validate add-default-browser-category --strict`
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
