# Proposal: fix alarm/timer UI confirmation on HyperOS

## Why

На Xiaomi HyperOS (`com.android.deskclock`) `AlarmClock.EXTRA_SKIP_UI=true` игнорируется: после `set_alarm` открывается экран «Новый будильник» с кнопкой ✓, но инструмент через ~20 мс возвращает «Будильник запрошен», агент сразу говорит «поставлен», галочка не нажата — будильник не сохраняется.

## What Changes

1. **`set_alarm` / `set_timer` post-launch verification** — после Intent не рапортовать успех мгновенно. Если Accessibility активен, подождать (~2 с) окно часов (`ScreenSnapshotWaiter` / polling), классифицировать снимок и вернуть:
   - `UI_CONFIRMATION_REQUIRED` + актуальный снимок, если открыта форма создания/подтверждения (✓ / Сохранить / ОК / …);
   - снимок списка будильников / экрана таймера с указанием проверить сохранение/запуск;
   - статус «системный запрос без UI», если экран часов не открылся (тихий `SKIP_UI` на стоке).
2. **Системный промпт RU/EN** — никогда не говорить «поставлен», пока не подтверждено; при форме подтверждения — нажать ✓ / Save / OK, затем `read_screen` и убедиться, что время есть в списке и включено; иначе честно сказать, на каком шаге остановились.
3. **Каталог приложений** — `com.ottai.seas` → `BLOOD_GLUCOSE`, `com.fitbit.FitbitMobile` → `HEALTH`.

## Capabilities

- `agent-tools` — post-launch verification, prompt rules, tool result honesty
- `default-apps` — known packages for Ottai / Fitbit

## Impact

Поведение `set_alarm` / `set_timer`, системный промпт, ranking default apps. Release E2E smoke остаётся детерминированным (моки LLM, без эмулятора).
