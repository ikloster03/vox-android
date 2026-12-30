# Tasks: fix-bottom-bar-vox-theme-ime

## 1. OpenSpec
- [x] proposal.md / tasks.md / delta `app-navigation`
- [x] `openspec validate fix-bottom-bar-vox-theme-ime --strict`

## 2. Bottom bar chrome + proportions
- [x] Убрать хардкод Telegram-синих цветов; брать цвета из `MaterialTheme.colorScheme`
- [x] `clip` pill/circle до `clickable`; активная подложка на всю вкладку (иконка + подпись) с `padding(4.dp)`
- [x] Ширина почти на весь экран; высота ~58–62.dp; иконка 22–24.dp; подпись 11–12.sp; gap контента под капсулой
- [x] Сохранить TalkBack (`Role.Tab`, `selected`, `contentDescription`, touch ≥48.dp)

## 3. Chat IME
- [x] Подтвердить `android:windowSoftInputMode="adjustResize"` у `MainActivity`
- [x] `imePadding` на корневом контенте; без двойного отступа с `navigationBarsPadding`
- [x] Скрывать плавающую капсулу и `VoxBottomBarContentGap` при видимом IME; возвращать при закрытии

## 4. Tests
- [x] Unit: метрики пропорций / policy «показывать капсулу»; IME скрывает бар на root tabs
- [x] Release E2E smoke: навигация без регрессий + IME/chrome contract
- [x] Обновить затронутые тесты

## 5. Verification
- [x] `./gradlew lintDebug testDebugUnitTest assembleDebug`
- [x] `./gradlew releaseE2eSmokeTest` ×2
