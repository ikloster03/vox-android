# Proposal: HyperOS device-run fixes + ROM profile strategies

## Why

Owner Xiaomi 17 / HyperOS 3.0.303.0 / Android 16 / TalkBack (Vox 0.28.1)
device run still fails after #79/#80:

1. Xiaomi Clock alarm delete needs long-press selection mode («Выбран 1 объект»).
2. Timer verifier reports `clock_idle` while the timer keeps running; stop is
   skipped so cleanup never runs.
3. Stopwatch start not found on unlabeled round button.
4. World-city leftovers skip `add_city`; cities are not persisted across runs.
5. Recents dismiss misses HyperOS cards (Contacts, Ya.Music, Ya.Maps).
6. VLC / Ya.Music media start failures; empty library must be UNSUPPORTED.
7. Media notification unmatched — HyperOS puts the player in Control Center.

OEM-specific routines are verified only on **HyperOS 3.0.303.0**. Other skins
(One UI, ColorOS, stock, other HyperOS/MIUI) may differ and must not silently
reuse Xiaomi heuristics as if verified.

## What Changes

1. **Device/ROM profile layer** — detect manufacturer/brand/model, ROM family +
   version (HyperOS via `ro.mi.os.*`, One UI / ColorOS when cheap), and target
   app `versionName`s. Key OEM strategies by profile; exact
   `HyperOS 3.0.303.0` is `oem_verified`; same HyperOS major/minor is
   `oem_compatible_untested`; everything else uses conservative `generic`
   (AOSP heuristics + abort on ambiguity; LLM agent path for custom-like steps).
2. **Report honesty** — every result carries `profile=` and
   `strategy=oem_verified|oem_compatible_untested|generic`; non-verified step
   failures set `needs_calibration=true` (or `UNSUPPORTED` /
   `profile_unverified`). Batch header: `device_profile=…`,
   `verified_profile=HyperOS 3.0.303.0`.
3. **Xiaomi Clock** — selection-mode delete (long-press → verify one Vox тест →
   Удалить); pack-start stale alarm cleanup by label; timer running via
   ticking/countdown/controls; mandatory timer/stopwatch idle cleanup even when
   stop is SKIPPED; stopwatch round-button heuristics; persistent world-city
   leftovers + alternate city when user owns the default.
4. **Recents** — label/alias/partial match, horizontal scroll, final batch sweep
   of packages foregrounded in the run; `apps_left_open=[…]`.
5. **Media** — VLC Audio→Треки / Video + empty=`no_local_media`; Ya.Music
   «Моя волна»; HyperOS Control Center media controls (`miui.systemui.plugin`).
6. **Strategy classes** — `HyperOsClockStrategy`, `HyperOsRecentsStrategy`,
   `HyperOsMediaControlsStrategy`, plus `Generic*` counterparts. Safety rules
   (no user alarms/cities/apps, no global pause) apply to all.

## Capabilities

- `app-explorer` (modify) — profile layer, clock/recents/media scenario contracts

## Impact

`:app` scenarios + mediacleanup + report formatters/tests, `:core-data` leftover
artifact table, `AGENTS.md` / docs device profile list, OpenSpec.

## Out of scope

- On-device verification by this agent / merge
- Calibrating One UI / ColorOS / Pixel beyond generic
- Clear-all Recents, closing Vox, global media pause
