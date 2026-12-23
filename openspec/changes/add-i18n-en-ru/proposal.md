# Proposal: add i18n (en / ru)

## Why

Vox UI, TalkBack labels, STT/TTS, and the agent system prompt are Russian-only. Users whose device language is English (or any non-Russian locale) need the app, voice recognition, spoken steps, and agent replies in English, with a clear Settings control and Android 13+ per-app language support. Default preference is **follow system**; **fallback language is English** when the system locale is not Russian.

## What Changes

1. **Android resources** — `res/values/strings.xml` becomes English (default/fallback); full Russian move to `res/values-ru/strings.xml`. Same for `:feature-a11y`. Add `res/xml/locales_config.xml` (`en`, `ru`) and `android:localeConfig` on `<application>`.
2. **`AppLanguage` controller** — preference `SYSTEM` | `EN` | `RU` in SharedPreferences; apply via `AppCompatDelegate.setApplicationLocales` (plus `attachBaseContext` locale wrap for Activities). Effective resolve: `SYSTEM` + system `ru*` → `RU`; `SYSTEM` + any other → `EN`; explicit `EN`/`RU` as chosen.
3. **Settings → Language** — hub row + compact screen (System / English / Русский), TalkBack ≥ 48.dp, `MaterialTheme.colorScheme` only.
4. **Extract remaining hardcoded UI / a11y strings** into resources (nav, chat, plan, memory, settings, overlay `contentDescription`s, formatting helpers, default-app category labels via `stringRes`).
5. **STT / TTS / agent** — effective locale (`en-US` / `ru-RU`) drives `RecognizerIntent` language, TTS `setLanguage`, agent system prompt + fallback spoken/status copy (`DefaultAppsPromptFormatter` localized).

Stored JSON ids (`DefaultAppCategory.id`, memory/plan keys) stay language-independent.

## Capabilities

- `i18n` (new) — language preference, resolve rules, resource parity, Settings Language UI
- `app-navigation` (MODIFIED) — Language hub destination; destination count
- `stt-tts` (MODIFIED) — STT/TTS language from effective app locale
- `agent-tools` (MODIFIED) — localized system prompt / formatter / fallback messages

## Impact

`:app` resources + i18n package + Settings UI; `:feature-a11y` strings; `:core-agent` prompt/formatter localization; `:core-audio-stt` STT language wiring; unit tests (resolve, string-key parity, formatter, STT/TTS locale); Release E2E hub destinations +1. Do not merge without green `lintDebug` / `testDebugUnitTest` / `assembleDebug` and `releaseE2eSmokeTest` ×2.
