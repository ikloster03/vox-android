# Tasks: add-i18n-en-ru

## 1. OpenSpec
- [x] proposal.md / tasks.md / deltas `i18n`, `app-navigation`, `stt-tts`, `agent-tools`
- [x] `openspec validate add-i18n-en-ru --strict`

## 2. Resources + locale config
- [x] Move Russian UI strings to `values-ru/strings.xml`; English default in `values/strings.xml`
- [x] `:feature-a11y` `values` (en) + `values-ru`
- [x] `locales_config.xml` + `android:localeConfig` in manifest
- [x] New Language / a11y / category string keys in both locales

## 3. AppLanguage controller
- [x] `AppLanguage` enum + pure `resolveEffective(preference, systemLocale)`
- [x] `LanguagePreferences` (SharedPreferences + StateFlow)
- [x] Apply locales (`AppCompatDelegate` + Activity `attachBaseContext`); wire in `VoxApp` / activities
- [x] Unit tests for resolve rules

## 4. Settings UI + string extraction
- [x] Route `language` in `VoxNavigation` / hub (+1 destination); Language screen
- [x] Replace hardcoded UI/TalkBack strings with `stringResource` / `getString`
- [x] Default-app category/group labels via string resources (ids stay stable)
- [x] String-key parity unit test (`values` vs `values-ru`, format specifiers)

## 5. STT / TTS / agent
- [x] Pass effective BCP-47 tag into STT engine; TTS `setLanguage`
- [x] Localized agent system prompt + fallback status/confirm copy
- [x] Localized `DefaultAppsPromptFormatter` header/labels
- [x] Unit tests: formatter locale, STT/TTS language selection

## 6. Verification
- [x] Update nav / Release E2E hub destination counts
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
