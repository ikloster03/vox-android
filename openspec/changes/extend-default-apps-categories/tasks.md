# Tasks: extend-default-apps-categories

## 1. OpenSpec
- [x] proposal.md / tasks.md / deltas `default-apps`, `agent-tools`
- [x] `openspec validate extend-default-apps-categories --strict`

## 2. Domain + catalog + manifest
- [x] 9 новых `DefaultAppCategory` (+ UI-группы); store остаётся обратно совместимым по id
- [x] `DefaultAppKnownPackages` — известные пакеты + keyword-эвристики
- [x] `InstalledAppsCatalog` — intent handlers (sms/audio/video) + heuristics в «Подходящие»
- [x] `<queries>`: `sms:` / `smsto:`, `ACTION_VIEW` `audio/*` / `video/*`

## 3. Settings UI
- [x] `DefaultAppsScreen` — 4 секции с заголовками, компактные строки, TalkBack ≥48.dp
- [x] Строки подсказки хаба при необходимости

## 4. Agent prompt
- [x] Правила для 9 категорий в `DEFAULT_SYSTEM_PROMPT`
- [x] Тесты formatter / orchestrator на новые id и ключевые фразы

## 5. Tests
- [x] Unit: store — новые категории persist / fromId
- [x] Unit: catalog — VLC, Spotify, Я.Музыка, YouTube, Rutube, SMS, Voice/Author.Today/Я.Книги, Mi Fitness, Ottai (эвристика), Я.Погода
- [x] Unit: prompt — новые категории и политика SMS / погода / сахар

## 6. Verification
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
