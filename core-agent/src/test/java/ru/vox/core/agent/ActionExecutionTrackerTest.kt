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
}
