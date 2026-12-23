package ru.vox.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VisionFallbackGateTest {

    @Test
    fun disabled_refuses() {
        val d = VisionFallbackGate.evaluate(
            enabled = false,
            callsThisTurn = 0,
            latestReadScreenJson = "[]",
            userText = "осмотри экран визуально",
            stallRecoveryHint = true,
        )
        assertFalse(d.allowed)
        assertEquals("vision_disabled", d.reasonCode)
    }

    @Test
    fun cap_exceeded_refuses() {
        val d = VisionFallbackGate.evaluate(
            enabled = true,
            callsThisTurn = VisionFallbackGate.MAX_CALLS_PER_TURN,
            latestReadScreenJson = "[]",
            userText = null,
            stallRecoveryHint = true,
        )
        assertFalse(d.allowed)
        assertEquals("vision_cap_exceeded", d.reasonCode)
    }

    @Test
    fun sparse_empty_tree_allows() {
        val d = VisionFallbackGate.evaluate(
            enabled = true,
            callsThisTurn = 0,
            latestReadScreenJson = "[]",
            userText = "открой меню",
            stallRecoveryHint = false,
        )
        assertTrue(d.allowed)
        assertEquals("sparse_screen", d.reasonCode)
    }

    @Test
    fun sparse_few_nodes_allows() {
        val json = """[{"id":1,"text":"","clickable":false},{"id":2,"text":"","clickable":false}]"""
        assertTrue(VisionFallbackGate.isSparseScreen(json))
        val d = VisionFallbackGate.evaluate(
            enabled = true,
            callsThisTurn = 1,
            latestReadScreenJson = json,
            userText = null,
            stallRecoveryHint = false,
        )
        assertTrue(d.allowed)
    }

    @Test
    fun rich_tree_without_hint_refuses() {
        val json =
            """[{"id":1,"text":"Заказать","clickable":true,"desc":"кнопка"},""" +
                """{"id":2,"text":"Корзина","clickable":true},""" +
                """{"id":3,"text":"Профиль","clickable":true},""" +
                """{"id":4,"text":"Ещё","clickable":true}]"""
        assertFalse(VisionFallbackGate.isSparseScreen(json))
        val d = VisionFallbackGate.evaluate(
            enabled = true,
            callsThisTurn = 0,
            latestReadScreenJson = json,
            userText = "нажми заказать",
            stallRecoveryHint = false,
        )
        assertFalse(d.allowed)
        assertEquals("fallback_not_needed", d.reasonCode)
    }

    @Test
    fun user_visual_ask_allows_even_on_rich_tree() {
        val json =
            """[{"id":1,"text":"Заказать","clickable":true},{"id":2,"text":"A","clickable":true},""" +
                """{"id":3,"text":"B","clickable":true},{"id":4,"text":"C","clickable":true}]"""
        val d = VisionFallbackGate.evaluate(
            enabled = true,
            callsThisTurn = 0,
            latestReadScreenJson = json,
            userText = "посмотри визуально где кнопка",
            stallRecoveryHint = false,
        )
        assertTrue(d.allowed)
        assertEquals("user_visual_ask", d.reasonCode)
    }

    @Test
    fun stall_recovery_allows() {
        val json =
            """[{"id":1,"text":"Заказать","clickable":true},{"id":2,"text":"A","clickable":true},""" +
                """{"id":3,"text":"B","clickable":true},{"id":4,"text":"C","clickable":true}]"""
        val d = VisionFallbackGate.evaluate(
            enabled = true,
            callsThisTurn = 0,
            latestReadScreenJson = json,
            userText = "продолжи",
            stallRecoveryHint = true,
        )
        assertTrue(d.allowed)
        assertEquals("stall_recovery", d.reasonCode)
    }

    @Test
    fun stall_vision_hint_only_when_enabled_and_unused() {
        assertTrue(
            VisionFallbackGate.stallVisionHint(
                localeIsRu = true,
                visionEnabled = true,
                visionUsedThisTurn = false,
            )!!.contains("Vision"),
        )
        assertEquals(
            null,
            VisionFallbackGate.stallVisionHint(
                localeIsRu = true,
                visionEnabled = false,
                visionUsedThisTurn = false,
            ),
        )
        assertEquals(
            null,
            VisionFallbackGate.stallVisionHint(
                localeIsRu = true,
                visionEnabled = true,
                visionUsedThisTurn = true,
            ),
        )
    }
}
