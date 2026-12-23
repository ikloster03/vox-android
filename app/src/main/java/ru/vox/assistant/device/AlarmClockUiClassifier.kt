package ru.vox.assistant.device

import java.util.Locale

/**
 * Classifies the post-[AlarmClock][android.provider.AlarmClock] screen so tools
 * do not claim an alarm/timer was saved when only a confirmation UI opened.
 */
object AlarmClockUiClassifier {

    enum class Kind { ALARM, TIMER }

    enum class Outcome {
        /** Create/edit form with an explicit save/confirm control. */
        UI_CONFIRMATION_REQUIRED,

        /** Clock app is visible (list / running timer) — verify on screen. */
        CLOCK_UI_OPEN,

        /** Foreground did not switch to a clock app (likely silent SKIP_UI). */
        NO_CLOCK_UI,
    }

    data class Classification(
        val outcome: Outcome,
        val packageName: String?,
        val matchedMarkers: List<String> = emptyList(),
    )

    private val confirmationTitleMarkers = listOf(
        "новый будильник",
        "new alarm",
        "редактировать будильник",
        "edit alarm",
        "новый таймер",
        "new timer",
        "set alarm",
        "set timer",
        "добавить будильник",
        "add alarm",
    )

    private val confirmationActionMarkers = listOf(
        "сохранить",
        "save",
        "готово",
        "done",
        "ок",
        "ok",
        "старт",
        "start",
        "confirm",
        "✓",
        "✔",
        "☑",
    )

    private val listOrRunningMarkers = listOf(
        "будильники",
        "alarms",
        "таймер",
        "timer",
        "timers",
        "секундомер",
        "stopwatch",
    )

    private val clockPackageNeedles = listOf(
        "deskclock",
        "alarmclock",
        "clockpackage",
        "clockpack",
        ".clock",
        "alarm",
    )

    fun isLikelyClockPackage(packageName: String?): Boolean {
        val pkg = packageName?.lowercase(Locale.US) ?: return false
        if (pkg in knownClockPackages) return true
        return clockPackageNeedles.any { needle ->
            when {
                needle.startsWith('.') -> pkg.contains(needle) || pkg.endsWith(needle.drop(1))
                else -> pkg.contains(needle)
            }
        }
    }

    fun classify(
        kind: Kind,
        packageName: String?,
        screenJson: String,
        knownClockPackages: Set<String> = this.knownClockPackages,
    ): Classification {
        val pkg = packageName?.takeIf { it.isNotBlank() }
        val haystack = screenJson.lowercase(Locale.getDefault())
        val isClock = pkg != null && (
            pkg.lowercase(Locale.US) in knownClockPackages.map { it.lowercase(Locale.US) }.toSet() ||
                isLikelyClockPackage(pkg)
            )

        if (!isClock) {
            return Classification(Outcome.NO_CLOCK_UI, pkg)
        }

        val titleHits = confirmationTitleMarkers.filter { haystack.contains(it) }
        val actionHits = confirmationActionMarkers.filter { haystack.contains(it) }
        val needsConfirm = when {
            titleHits.isNotEmpty() -> true
            // HyperOS often shows only ✓ / content-desc without a long title in the distill.
            actionHits.isNotEmpty() && looksLikeEditorForm(haystack, kind) -> true
            else -> false
        }
        if (needsConfirm) {
            return Classification(
                outcome = Outcome.UI_CONFIRMATION_REQUIRED,
                packageName = pkg,
                matchedMarkers = (titleHits + actionHits).distinct(),
            )
        }

        val listHits = listOrRunningMarkers.filter { haystack.contains(it) }
        return Classification(
            outcome = Outcome.CLOCK_UI_OPEN,
            packageName = pkg,
            matchedMarkers = listHits,
        )
    }

    private fun looksLikeEditorForm(haystack: String, kind: Kind): Boolean {
        val timeLike = Regex("""\b\d{1,2}\s*[:.]\s*\d{2}\b""").containsMatchIn(haystack)
        return when (kind) {
            Kind.ALARM -> timeLike || haystack.contains("hour") || haystack.contains("час")
            Kind.TIMER ->
                timeLike ||
                    haystack.contains("minute") ||
                    haystack.contains("минут") ||
                    haystack.contains("second") ||
                    haystack.contains("секунд")
        }
    }

    /** Known AOSP / OEM clock packages used for classification defaults. */
    val knownClockPackages: Set<String> = setOf(
        "com.google.android.deskclock",
        "com.android.deskclock",
        "com.sec.android.app.clockpackage",
        "com.android.deskclock.go",
        "com.huawei.deskclock",
        "com.coloros.alarmclock",
        "com.oneplus.deskclock",
        "com.samsung.android.app.clockpack",
        "com.miui.clock",
    )
}
