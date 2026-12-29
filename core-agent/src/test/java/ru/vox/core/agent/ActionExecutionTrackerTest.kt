package ru.vox.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionExecutionTrackerTest {

    @Test
    fun startBeginComplete_updatesSnapshotAndLastStep() {
        val logs = mutableListOf<String>()
        val spoken = mutableListOf<String>()
        val tracker = ActionExecutionTracker(
            listener = object : ActionExecutionTracker.Listener {
                override fun onSpeakStep(phrase: String) {
                    spoken += phrase
                }

                override fun onLog(tag: String, message: String) {
                    logs += "$tag:$message"
                }
            },
        )

        tracker.start(instruction = "Отправь маме привет в Telegram")
        assertTrue(tracker.isRunning())

        val step = tracker.beginStep(
            type = "open_app",
            humanDescription = "Открываю Telegram",
            packageName = "org.telegram.messenger",
            bounds = ActionStepBounds(10, 20, 110, 80),
        )
        tracker.completeStep(step, result = "ok")

        assertEquals("Открываю Telegram", tracker.snapshot.value.lastCompletedStep?.humanDescription)
        assertTrue(spoken.contains("Открываю Telegram"))
        assertTrue(logs.any { it.startsWith("ActionStep:") && it.contains("pkg=org.telegram.messenger") })
        assertTrue(logs.any { it.contains("bounds=[10,20,110,80]") })

        tracker.complete()
        assertEquals(ActionRunState.IDLE, tracker.snapshot.value.state)
        assertEquals("Открываю Telegram", tracker.snapshot.value.lastCompletedStep?.humanDescription)
    }

    @Test
    fun pause_setsPausedAndSpeaksNotice() {
        val spoken = mutableListOf<String>()
        val tracker = ActionExecutionTracker(
            listener = object : ActionExecutionTracker.Listener {
                override fun onSpeakStep(phrase: String) {
                    spoken += phrase
                }
            },
        )
        tracker.start("Сделай что-нибудь")
        val step = tracker.beginStep("click", "Нажимаю Отправить")
        tracker.completeStep(step)
        val paused = tracker.pause(reason = "user")
        assertEquals(ActionRunState.PAUSED, paused.state)
        assertTrue(tracker.isPaused())
        assertTrue(spoken.any { it.contains("паузу", ignoreCase = true) })
        assertEquals("Нажимаю Отправить", paused.lastCompletedStep?.humanDescription)
    }

    @Test
    fun beginStep_whilePaused_throws() {
        val tracker = ActionExecutionTracker()
        tracker.start("task")
        tracker.pause()
        var threw = false
        try {
            tracker.beginStep("click", "Нажимаю")
        } catch (_: ActionPausedException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun speechDedupesIdenticalSteps() {
        val spoken = mutableListOf<String>()
        val tracker = ActionExecutionTracker(
            listener = object : ActionExecutionTracker.Listener {
                override fun onSpeakStep(phrase: String) {
                    spoken += phrase
                }
            },
        )
        tracker.start("task")
        tracker.beginStep("a", "Ищу чат Мама")
        tracker.beginStep("b", "Ищу чат Мама")
        assertEquals(1, spoken.count { it == "Ищу чат Мама" })
    }

    @Test
    fun lastActionSummary_includesStatus() {
        val tracker = ActionExecutionTracker()
        assertTrue(tracker.lastActionSummary().contains("неизвестен") || tracker.lastActionSummary().contains("нет"))
        tracker.start("Открой Telegram")
        val step = tracker.beginStep("open_app", "Открываю Telegram")
        tracker.completeStep(step)
        tracker.pause()
        val summary = tracker.lastActionSummary()
        assertTrue(summary.contains("Открываю Telegram"))
        assertTrue(summary.contains("паузе"))
    }

    @Test
    fun start_setsDefaultChipLabelAndLogsActionStep() {
        val logs = mutableListOf<String>()
        val overlays = mutableListOf<ActionRunSnapshot>()
        val tracker = ActionExecutionTracker(
            listener = object : ActionExecutionTracker.Listener {
                override fun onLog(tag: String, message: String) {
                    logs += "$tag:$message"
                }

                override fun onOverlay(snapshot: ActionRunSnapshot) {
                    overlays += snapshot
                }
            },
        )
        tracker.start("Открой настройки")
        assertEquals("Выполняю…", tracker.snapshot.value.currentStepLabel)
        assertTrue(logs.any { it.startsWith("ActionStep:") && it.contains("state=RUNNING") })
        assertTrue(overlays.any { it.state == ActionRunState.RUNNING && it.currentStepLabel == "Выполняю…" })
    }

    @Test
    fun cancel_setsCancelledThenIdle_andDoesNotPause() {
        val logs = mutableListOf<String>()
        var cancelledReason: String? = null
        var paused = false
        val tracker = ActionExecutionTracker(
            listener = object : ActionExecutionTracker.Listener {
                override fun onLog(tag: String, message: String) {
                    logs += "$tag:$message"
                }

                override fun onPaused(snapshot: ActionRunSnapshot) {
                    paused = true
                }

                override fun onCancelled(snapshot: ActionRunSnapshot, reason: String?) {
                    cancelledReason = reason
                }
            },
        )
        tracker.start("Сделай шаг", planTaskId = "task-1")
        val step = tracker.beginStep("open_app", "Открываю приложение")
        tracker.completeStep(step)
        val cancelled = tracker.cancel(reason = "overlay_stop")
        assertEquals(ActionRunState.CANCELLED, cancelled.state)
        assertEquals("overlay_stop", cancelledReason)
        assertFalse(paused)
        assertFalse(tracker.isRunning())
        assertFalse(tracker.isPaused())
        assertEquals(ActionRunState.IDLE, tracker.snapshot.value.state)
        assertTrue(logs.any { it.contains("state=CANCELLED") && it.contains("overlay_stop") })
        // Second cancel while idle is a no-op (no retry / no second onCancelled).
        cancelledReason = null
        tracker.cancel(reason = "overlay_stop_again")
        assertEquals(null, cancelledReason)
    }

    @Test
    fun updateTarget_logsBoundsWithoutChangingRunState() {
        val logs = mutableListOf<String>()
        val tracker = ActionExecutionTracker(
            listener = object : ActionExecutionTracker.Listener {
                override fun onLog(tag: String, message: String) {
                    logs += "$tag:$message"
                }
            },
        )
        tracker.start("Кликни кнопку")
        tracker.updateTarget(
            bounds = ActionStepBounds(12, 34, 120, 90),
            packageName = "com.android.settings",
            label = "Нажимаю Wi‑Fi",
        )
        assertTrue(tracker.isRunning())
        assertEquals(ActionStepBounds(12, 34, 120, 90), tracker.snapshot.value.targetBounds)
        assertEquals("com.android.settings", tracker.snapshot.value.packageName)
        assertTrue(tracker.snapshot.value.currentStepLabel!!.contains("Wi"))
        assertTrue(logs.any { it.startsWith("ActionStep:") && it.contains("bounds=[12,34,120,90]") })
    }
}
