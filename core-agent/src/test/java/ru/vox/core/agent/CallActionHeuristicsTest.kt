package ru.vox.core.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallActionHeuristicsTest {

    @Test
    fun detectsDirectCallRequest() {
        assertTrue(CallActionHeuristics.looksLikeDirectCallRequest("Позвони маме"))
        assertTrue(CallActionHeuristics.looksLikeDirectCallRequest("набери папу"))
        assertFalse(CallActionHeuristics.looksLikeDirectCallRequest("позвони маме через telegram"))
        assertFalse(CallActionHeuristics.looksLikeDirectCallRequest("позвони маме в телеграм"))
        assertFalse(CallActionHeuristics.looksLikeDirectCallRequest("какая погода"))
    }

    @Test
    fun detectsCallClaims() {
        assertTrue(CallActionHeuristics.claimsCallAction("Звоню маме."))
        assertTrue(CallActionHeuristics.claimsCallAction("Набираю номер."))
        assertFalse(CallActionHeuristics.claimsCallAction("Контакт не найден."))
    }
}
