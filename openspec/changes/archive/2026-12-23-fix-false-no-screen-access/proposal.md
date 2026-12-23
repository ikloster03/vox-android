# Proposal: fix false «нет доступа к экрану» + HyperOS island + step TTS

## Why

На Xiaomi 17 (HyperOS / Android 16) в Vox 0.12.0 при запросе «сколько осталось до конца таймера» после сворачивания `com.android.deskclock`:

1. Снимок a11y берёт 3-узловой островок `miui.systemui.plugin` вместо основного приложения / лаунчера.
2. LLM на 1-м шаге отвечает `tools=[]` фразой «доступа к экрану таймера у меня нет», хотя Accessibility включён и есть `open_app` / `read_screen`.
3. Повтор с «посмотри в приложении» уже вызывает `open_app` и читает экран нормально — значит отказ ложный.
4. Параллельно озвучка шагов говорит «Нажать элемент 36» и «Открыть приложение com.android.deskclock» до резолва человекочитаемого имени.

## What Changes

- Усилить `DEFAULT_SYSTEM_PROMPT`: при включённом Accessibility Vox **имеет** доступ через `open_app` / `read_screen` / `ui_action`; для данных из приложений (таймер, будильник, почта, заметки, …) сначала открыть дефолтное приложение и прочитать экран; **никогда** не отвечать «нет доступа к экрану/приложению» без попытки.
- В `runReactLoop` — однократный retry-nudge, если на первом ответе `tools=[]`, Accessibility доступен, и текст — ложный отказ про отсутствие доступа к экрану/приложению.
- В `AccessibilityWindowPicker` / `VoxAccessibilityService` — не давать мелкому системному островку (`miui.systemui.plugin`, a11y overlay, тонкий systemui) затмевать `TYPE_APPLICATION` с большим деревом.
- Озвучка `open_app` / `ui_action`: displayName («Открываю Часы») и label узла («Нажимаю Таймер»), без сырых packageName / «элемент 36».

## Capabilities

- `agent-tools` — prompt + screen-access denial nudge
- `action-transparency` — human step TTS for open_app / ui_action
- (a11y window pick — поведение сервиса; контракт в delta `agent-tools` / scenario picker)

## Impact

`AgentOrchestrator`, `CallActionHeuristics`, `AccessibilityWindowPicker`, `VoxAccessibilityService`, `ActionStepSpeechFormatter` / `ToolCallFormatter`, `AssistRuntime` / Test screen wiring. Release E2E остаётся детерминированным.
