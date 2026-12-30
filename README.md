**English** · [Русский](README.ru.md)

# Vox — an accessible voice assistant for Android

<p align="center">
  <img src="docs/vox-voice.png" width="160" height="160" alt="Vox logo, a mint speech bubble with three sound bars on dark green" />
</p>

Vox works alongside **TalkBack** on Android 12+ (API 31+, arm64-v8a). Use speech or text to open apps, read the current screen, interact with controls or send a Telegram message. Vox asks before deleting anything. If you omit the channel and have no default app, Vox asks which app to use.

## Set up Vox

1. Install an APK from [GitHub Releases](https://github.com/ikloster03/vox-android/releases) or build a debug APK below.
2. Select Vox as the default digital assistant in Android settings. Use your device's assistant shortcut to start a voice session.
3. Under Accessibility, enable Vox and leave TalkBack on. Vox uses accessibility actions to click, edit and scroll. Only grant this access if you trust Vox to read and operate the screen.
4. Grant microphone permission in Setup or Android app settings. On Xiaomi devices, allow autostart and unrestricted battery use if HyperOS or MIUI stops the service in the background.

### Choose a provider and try a command

On the **LLM** screen, enter a DeepSeek key (`https://api.deepseek.com/v1`, `deepseek-chat`) or configure an OpenAI-compatible endpoint, model, key and optional headers. Keys use EncryptedSharedPreferences backed by Android Keystore. The local fallback provider is a stub. Consider what task and screen data you share with a remote provider.

In **Test**, type “Open Settings” or start a voice command. Inspect the reply, tool calls and condensed screen JSON before trying a sensitive action.

### On-device speech recognition

Under **Settings → Models**, select the system recognizer or TinyASR. TinyASR uses the app language (English or Russian). It detects the end of speech, times out after 8 seconds of silence and caps recording at 30 seconds.

Vox downloads the [TinyASR model](https://huggingface.co/TelegramMessenger/TinyASR) (~32 MiB) and Silero VAD (~2 MiB) on demand, checks size and SHA-256 and extracts them into app storage (~39 MiB). If the library or model is unavailable, Vox falls back to the system recognizer.

CI verifies the checksum of the bundled arm64 library `libvox_tinyasr.so`. To rebuild it, use `./scripts/build-tinyasr-ndk.sh` with rustup and the NDK versions in `native/tinyasr/`.

## Build and test

Install JDK 17 and Android SDK 35. Set `sdk.dir` in local.properties to your SDK path.

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug
./gradlew releaseE2eSmokeTest
```

Debug APK location — `app/build/outputs/apk/debug/app-debug.apk`.

The deterministic release smoke suite mocks the LLM and weather services. It exercises voice input, Telegram confirmation, tool results and click recovery without a network or emulator. See [device checks](AGENTS.md) for what still needs hardware.

## Kotlin and Jetpack Compose modules

| Module | Responsibility |
| --- | --- |
| `:app` | Compose screens, setup, provider settings and command testing |
| `:core-data` | Local data storage |
| `:core-debug` | Ring buffer, redaction and diagnostic export |
| `:core-llm` | OpenAI-compatible client, local stub and fallback routing |
| `:core-agent` | Orchestration, tools and confirmation policy |
| `:core-audio-stt` | Audio focus, TinyASR and system speech recognition |
| `:feature-voice-assistant` | VoiceInteractionService and ACTION_ASSIST |
| `:feature-a11y` | Accessibility service, screen summaries and TalkBack integration |

## Contributing

Read the [contribution guide](CONTRIBUTING.md) and [code of conduct](CODE_OF_CONDUCT.md).
Any AI-generated code requires review by a different model using the [Vox checklist](docs/llm-review.md).
Report vulnerabilities [privately](SECURITY.md).

## CI and releases

[CI](.github/workflows/ci.yml) validates the wrapper, tests, lint and debug build. [Commitlint](.github/workflows/commitlint.yml) checks PR titles and commits. Only [Release APK](.github/workflows/release.yml) publishes APKs, with SHA-256 and changelogen notes. See the [changelog](CHANGELOG.md).

For updates to install over previous releases, keep the same signing key. Store the base64 keystore in the Actions secret `VOX_KEYSTORE_BASE64` and set `VOX_KEYSTORE_PASSWORD`, `VOX_KEY_ALIAS` and `VOX_KEY_PASSWORD`. Never commit signing material. Local builds use `VOX_KEYSTORE_PATH` for the file. Without release credentials the workflow warns and uses debug signing.

Push a new SemVer tag such as `v0.1.0` or run **Actions → Release APK** and select a patch, minor or major bump and optional pre-release. The manual workflow increments the latest stable version, starting from 0.0.0 if needed.

## License

Vox source is [MIT](LICENSE). Distributing an APK with [TinyASR](https://github.com/dkaraush/tinyasr) is subject to GPL-3.0-or-later with an additional app store permission. See [NOTICE](NOTICE) for third-party terms and model credits.
