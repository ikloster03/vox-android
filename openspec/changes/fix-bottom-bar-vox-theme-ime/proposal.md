# Proposal: fix bottom bar Vox theme, proportions, and chat IME

## Why

После PR с Telegram-style нижней капсулой плавающее меню остаётся визуально «чужим»: хардкод тёмно-синего фона и голубого акцента Telegram на фоне глубокой тёмно-зелёной темы Vox. Ripple прямоугольный и выходит за капсулу; активная подложка только вокруг иконки; пропорции уже и выше, чем у Telegram. На экране «Чат» системная клавиатура перекрывает поле «Сообщение» и кнопки «Отправить» / «Голос».

## What Changes

1. **Цвета капсулы из `MaterialTheme.colorScheme`** — поверхность, обводка, активный `primary`, неактивный `onSurfaceVariant`; без Telegram `#1E2C3A` / `#4EA4F6`.
2. **Скруглённый ripple и полная активная подложка** — `clip(RoundedCornerShape(50%))` строго до `clickable`; selected tint оборачивает иконку + подпись с внутренним `padding(4.dp)`.
3. **Пропорции как в Telegram** — почти на всю ширину (`fillMaxWidth` + horizontal `16.dp`), высота ~58–62.dp, иконка 22–24.dp, подпись 11–12.sp; TalkBack ≥48.dp.
4. **IME на «Чат»** — `adjustResize` (уже в манифесте), `imePadding` без двойного inset с nav bars; при открытой клавиатуре скрывать плавающую капсулу и `VoxBottomBarContentGap`, чтобы поле ввода и кнопки были над IME; при закрытии — капсула возвращается.

## Capabilities

- `app-navigation` (modify) — chrome нижней капсулы, пропорции, поведение при IME

## Impact

Compose UI (`TelegramBottomBar`, `MainActivity` / корневой layout, при необходимости `ChatScreen` / theme tokens). Агент, STT/TTS, overlay и бизнес-сценарии Release E2E не меняются; добавляются unit-тесты метрик / IME-visibility policy. Не мержить без зелёных `lintDebug` / `testDebugUnitTest` / `assembleDebug` и `releaseE2eSmokeTest` ×2.
