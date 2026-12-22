# Design: AppNavigationRecovery

## Goals

- Не ломать текущий контекст, если целевой чат уже открыт.
- Восстанавливать навигацию детерминированно (конечное число шагов).
- Давать ReAct-агенту достаточно контекста экрана при полном провале.

## Pure vs Android edge

| Pure (unit-tested) | Android I/O |
|--------------------|-------------|
| `TelegramChatContext` | `VoxAccessibilityService.performGlobalBack/Home` |
| `AppNavigationRecovery` | `TelegramAdapter` orchestration + delays |
| `ScreenFailureContext` | `AppLauncher.relaunchClean` |

`AppNavigationRecovery.recover` принимает suspend-колбэки (`pressBack`, `goHome`, `relaunchApp`, `isRecovered`, `settle`), чтобы тесты подменяли I/O без Robolectric.

## Flow (`send_telegram_message`)

```
open / ensure Telegram
├─ already in target chat? → type + send
├─ list / search → open chat → type + send
└─ navigation miss?
   ├─ L1 Back ×≤3 (settle ~400ms, recheck after each)
   │   └─ recovered → retry open-chat path (без relaunch)
   └─ L2 HOME + clean relaunch → ровно 1 полный повтор attempt
       └─ still fail → ScreenFailureContext (pkg, nodes, recovery steps)
```

Инвариант: `allowRelaunch=false` на повторной попытке после L2 → нет циклов.

## Logging

`VoxDebugLog.i("Recovery", …)` на каждом Back / Home / relaunch / recovered / exhausted.
