# Device / ROM profiles for Explorer scenarios

Builtin scenario strategies (Clock, Recents dismiss, media notification controls)
are keyed by a runtime **device/ROM profile**.

## Verified profile

| Field | Value |
| --- | --- |
| Device | Xiaomi 17 |
| Android | 16 |
| ROM | **HyperOS 3.0.303.0** |
| TalkBack | on |
| Wire | `HyperOS 3.0.303.0` |

This is the only profile marked `oem_verified` for HyperOS Clock / Recents /
Control Center media routines.

## Strategy tiers

| Tier | Wire | When |
| --- | --- | --- |
| OEM verified | `oem_verified` | Exact `HyperOS 3.0.303.0` |
| OEM compatible (untested) | `oem_compatible_untested` | Same HyperOS major or minor version (3.x), or a different target app version |
| Generic | `generic` | One UI, ColorOS, stock Pixel, MIUI, other HyperOS majors, unknown — AOSP heuristics; abort on ambiguity |

## Detection inputs

- `Build.MANUFACTURER`, `Build.BRAND`, `Build.MODEL`
- HyperOS: `ro.mi.os.version.name` / `ro.mi.os.version.incremental` (SystemProperties
  reflection or `getprop`), plus `Build.VERSION.INCREMENTAL`
- One UI: `ro.build.version.oneui` (when present)
- MIUI: `ro.miui.ui.version.name` (when present)
- ColorOS: `ro.build.version.oplusrom` / `ro.build.version.opporom` (when present)
- App `versionName` for deskclock, launcher/recents host, systemui / plugin

## Report fields

- Per scenario: `profile=<rom version>`,
  `strategy=oem_verified|oem_compatible_untested|generic`,
  `needs_calibration=true` on failures under non-verified profiles;
  `UNSUPPORTED` with `profile_unverified` when no generic strategy exists
- Batch header: `device_profile=…`, `verified_profile=HyperOS 3.0.303.0`
- Batch footer: `apps_left_open=[…]` after the final Recents sweep

## Strategy classes

- `HyperOsClockStrategy` / `GenericClockStrategy`
- `HyperOsRecentsStrategy` / `GenericRecentsStrategy`
- `HyperOsMediaControlsStrategy` / `GenericMediaControlsStrategy`

Safety rules (never touch user alarms/cities/apps; no Clear All; no global media
pause) apply to every strategy. Generic must be at least as conservative.

## Strategy keys

| Domain | Target package |
| --- | --- |
| Clock | `com.android.deskclock` |
| Recents | `com.miui.home` |
| Media controls | `miui.systemui.plugin` |

Keys live in `ScenarioStrategySelector.KEYS`. Set `appVersionPrefix` on a key to
also pin the verified app version. To support another skin, add its strategy
classes and a key for that ROM family.

## Generic fallback

Read-only scenarios (calendar, weather, health) that fail under the generic
strategy are retried once through the normal agent path and re-verified.
Mutating scenarios never use this fallback.
