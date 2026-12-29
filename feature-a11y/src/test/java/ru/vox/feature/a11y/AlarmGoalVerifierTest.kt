package ru.vox.feature.a11y

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmGoalVerifierTest {

    @Test
    fun existsAndOn_passes() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val result = AlarmGoalVerifier.verify(
            nodes,
            AlarmGoalVerifier.Goal("12:00", desiredChecked = true),
        )
        assertTrue(result.found)
        assertTrue(result.passed)
        assertEquals(true, result.checked)
        assertTrue(result.honestMessage.contains("12:00"))
        assertTrue(result.honestMessage.contains("включ"))
    }

    @Test
    fun existsAndOff_failsHonest() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val result = AlarmGoalVerifier.verify(
            nodes,
            AlarmGoalVerifier.Goal("13:30", desiredChecked = true),
        )
        assertTrue(result.found)
        assertFalse(result.passed)
        assertEquals(false, result.checked)
        assertTrue(result.honestMessage.contains("13:30"))
        assertTrue(result.honestMessage.contains("выключен"))
    }

    @Test
    fun missing_fails() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val result = AlarmGoalVerifier.verify(
            nodes,
            AlarmGoalVerifier.Goal("03:33", desiredChecked = true),
        )
        assertFalse(result.found)
        assertFalse(result.passed)
        assertTrue(result.honestMessage.contains("не найден"))
    }

    @Test
    fun cancelOff_passes() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val result = AlarmGoalVerifier.verify(
            nodes,
            AlarmGoalVerifier.Goal("14:32", desiredChecked = false),
        )
        assertTrue(result.passed)
        assertTrue(result.honestMessage.contains("выключен"))
    }

    @Test
    fun turnGateOverridesFalseSuccess() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        val decision = AlarmGoalTurnGate.evaluate(
            instruction = "Отмени этот будильник и поставь будильник на 13 часов 30 минут",
            previousAlarmTime = "14:32",
            nodes = nodes,
            proposedMarkCompleted = true,
            proposedSpeech = "всё ок, будильник на 13:30 включён",
        )
        assertTrue(decision.applicable)
        assertFalse(decision.markCompleted)
        assertFalse(decision.verification!!.allPassed)
        assertTrue(decision.spokenOverride!!.contains("13:30"))
        assertTrue(decision.spokenOverride!!.contains("выключен"))
        assertTrue(decision.retryGoals.any { it.timeHhMm == "13:30" && it.desiredChecked })
    }

    @Test
    fun parserMixedCancelThisAndSet() {
        val goals = AlarmGoalParser.parse(
            "Отмени этот будильник и поставь будильник на 13 часов 30 минут",
            previousAlarmTime = "14:32",
        )
        assertEquals(2, goals.size)
        assertTrue(goals.any { it.timeHhMm == "14:32" && !it.desiredChecked && it.fromPreviousContext })
        assertTrue(goals.any { it.timeHhMm == "13:30" && it.desiredChecked })
    }

    @Test
    fun distilledFixtureExposesChecked() {
        val nodes = XiaomiClockAlarmListFixture.distilledViaSnapshots()
        val t1330 = nodes.first { it.row?.contains("13:30") == true && it.checked != null }
        assertEquals(false, t1330.checked)
        val t1200 = nodes.first { it.row?.contains("12:00") == true && it.checked != null }
        assertEquals(true, t1200.checked)
    }

    private class FakeClock(
        var nodes: List<ScreenDistiller.DistilledNode>,
        var clockOpen: Boolean = true,
        val flips: Boolean = true,
        val afterScroll: List<ScreenDistiller.DistilledNode>? = null,
    ) : AlarmGoalTurnGate.Device {
        val clicks = mutableListOf<String>()
        var scrolls = 0
        var opened = 0
        override suspend fun read() = if (clockOpen) nodes else emptyList()
        override suspend fun isClockForeground() = clockOpen
        override suspend fun openAlarmList(): Boolean { opened++; clockOpen = true; return true }
        override suspend fun scroll(down: Boolean): Boolean {
            scrolls++
            afterScroll?.let { nodes = it }
            return true
        }
        override suspend fun click(node: ScreenDistiller.DistilledNode, label: String): Boolean {
            clicks += label
            if (flips) nodes = nodes.map { if (it.id == node.id) it.copy(checked = !it.checked!!) else it }
            return true
        }
        override suspend fun settle() {}
    }

    private val goals = AlarmGoalParser.parse(
        "Отмени этот будильник и поставь будильник на 13 часов 30 минут",
        previousAlarmTime = "14:32",
    )

    @Test
    fun runRecoversOnceAndReportsVerifiedState() = runBlocking {
        val clock = FakeClock(XiaomiClockAlarmListFixture.nodes())
        val decision = AlarmGoalTurnGate.run(goals, clock, ToggleFlapGuard())
        assertEquals(listOf("Включаю будильник 13:30"), clock.clicks)
        assertTrue(decision.markCompleted)
        assertEquals("Будильник на 14:32 выключен. Будильник на 13:30 включён", decision.spokenOverride)
    }

    @Test
    fun runReportsHonestlyWhenRecoveryFails() = runBlocking {
        val clock = FakeClock(XiaomiClockAlarmListFixture.nodes(), flips = false)
        val decision = AlarmGoalTurnGate.run(goals, clock, ToggleFlapGuard())
        assertEquals(1, clock.clicks.size)
        assertFalse(decision.markCompleted)
        assertTrue(decision.spokenOverride!!.contains("Будильник на 13:30 есть, но выключен"))
    }

    @Test
    fun runOpensClockAndScrollsToRow() = runBlocking {
        val all = XiaomiClockAlarmListFixture.nodes()
        val top = all.filterNot { it.row?.startsWith("14:32") == true || it.text == "14:32" }
        val clock = FakeClock(top, clockOpen = false, afterScroll = all)
        val decision = AlarmGoalTurnGate.run(
            listOf(AlarmGoalVerifier.Goal("14:32", false)),
            clock,
            ToggleFlapGuard(),
        )
        assertEquals(1, clock.opened)
        assertEquals(1, clock.scrolls)
        assertTrue(decision.markCompleted)
    }

    @Test
    fun parserVariants() {
        assertEquals(listOf("07:00"), AlarmGoalParser.parse("Поставь будильник на 7 утра").map { it.timeHhMm })
        assertEquals(listOf("19:30"), AlarmGoalParser.parse("Поставь будильник на 7:30 вечера").map { it.timeHhMm })
        assertEquals(listOf("16:30"), AlarmGoalParser.parse("Set an alarm for 4:30 PM").map { it.timeHhMm })
        assertFalse(AlarmGoalParser.parse("Выключи будильник на 12:00").single().desiredChecked)
        assertTrue(AlarmGoalParser.parse("Включён ли будильник на 13:30?").isEmpty())
        assertTrue(AlarmGoalParser.parse("Удали будильник на 13:30").isEmpty())
        assertTrue(AlarmGoalParser.parse("Не включай будильник на 13:30").isEmpty())
        val reversed = AlarmGoalParser.parse("Поставь будильник на 8:00 и выключи будильник на 9:00")
        assertEquals(listOf("08:00" to true, "09:00" to false), reversed.map { it.timeHhMm to it.desiredChecked })
    }

    @Test
    fun sessionContextRemembersActualAlarm() {
        val ctx = AlarmSessionContext()
        ctx.beginTask("Поставь будильник на 1 час тридцать минут")
        ctx.noteSetAlarm("14:32")
        assertEquals("14:32", ctx.currentGoals().single().timeHhMm)
        ctx.finishTask(null)
        ctx.beginTask("Отмени этот будильник и поставь будильник на 13 часов 30 минут")
        assertEquals(false, ctx.goalFor("14:32")!!.desiredChecked)
        assertTrue(ctx.promptBlock(true)!!.contains("14:32"))
    }

    @Test
    fun existingOneOffIsReused() {
        val nodes = XiaomiClockAlarmListFixture.nodes()
        assertTrue(AlarmGoalVerifier.existingOneOff(nodes, "13:30", null) != null)
        assertEquals(null, AlarmGoalVerifier.existingOneOff(nodes, "12:00", null))
    }
}
