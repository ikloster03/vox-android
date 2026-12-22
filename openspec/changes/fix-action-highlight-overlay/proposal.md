# Proposal: fix action highlight overlay on device

## Why

На реальном устройстве (Xiaomi 17 / HyperOS / Android 16, TalkBack) после Vox 0.8.0 оверлей подсветки действий **не появляется**. В пользовательской диагностике нет строк `ActionOverlay` / `ActionStep`, хотя a11y-сервис подключён.

Расследование показало несколько связанных дефектов:

1. **`ActionHighlightOverlay` берёт `WindowManager` и context View из `applicationContext`**. Для `TYPE_ACCESSIBILITY_OVERLAY` нужен context / WM самого `AccessibilityService` — иначе `addView` падает с BadToken / permission (часто тихо через `runCatching`) или окно не рисуется на OEM.
2. **Экран «Тест»** строит отдельный `AgentOrchestrator` без `ActionTransparencyCoordinator.beginUserTask` / `noteToolStep` — шаги и оверлей не стартуют; это хорошо совпадает с логом без `ActionStep`.
3. **Bounds целевого элемента** почти никогда не передаются в трекер (клики a11y не репортят highlight), поэтому даже при успехе видна только рамка без подсветки узла.
4. События skip/attach иногда пишутся уровнем `D` или не покрывают probe-путь; нет ручной кнопки проверки оверлея на «Тест».

## What Changes

- Использовать **context `AccessibilityService`** (не `applicationContext`) для `WindowManager` и overlay `View`; усилить визуал; гарантированно логировать attach/show/update/hide/error/skip в `VoxDebugLog`.
- Вынести testable policy для валидности context / флагов окна.
- Протянуть трекер на пути «Тест» + кнопка «Проверить подсветку».
- Репортить bounds при semantic click / ui_action в трекер через hooks.
- Покрыть unit-тестами policy и логирование skip/диагностики.

## Capabilities

- `action-transparency` — оверлей, трекер, диагностика, TalkBack-невидимость (delta поверх `add-action-transparency-plan`)

## Impact

Поведение оверлея на реальных устройствах, экран «Тест», диагностический буфер. TalkBack-контракт и Release E2E smoke не должны деградировать.
