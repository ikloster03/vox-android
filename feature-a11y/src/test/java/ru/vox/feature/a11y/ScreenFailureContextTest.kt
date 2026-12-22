package ru.vox.feature.a11y

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenFailureContextTest {

    @Test
    fun formatIncludesPkgKeyNodesAndRecoverySteps() {
        val nodes = listOf(
            ScreenDistiller.DistilledNode(1, text = "Разрешить", clickable = true),
            ScreenDistiller.DistilledNode(2, text = "Отмена", clickable = true),
            ScreenDistiller.DistilledNode(3, desc = "Закрыть", clickable = true),
            ScreenDistiller.DistilledNode(4, text = "Доступ?", editable = false),
        )
        val message = ScreenFailureContext.format(
            reason = "Открыт Telegram — продолжаю через экран. Не найдено поле поиска.",
            packageName = "org.telegram.messenger.web",
            nodes = nodes,
            recoverySteps = listOf(
                "back: global_back #1 ok=true [ok]",
                "back: exhausted_after_3 [fail]",
                "relaunch: ok",
                "retry_after_relaunch: fail",
            ),
        )
        assertTrue(message.contains("pkg=org.telegram.messenger.web"))
        assertTrue(message.contains("узлы=["))
        assertTrue(message.contains("Разрешить") || message.contains("btn:«Разрешить»"))
        assertTrue(message.contains("recovery=["))
        assertTrue(message.contains("global_back"))
        assertTrue(message.contains("relaunch"))
        assertTrue(message.contains(ScreenFailureContext.DO_NOT_CLAIM_SENT))
        assertFalse(message.contains(TelegramAdapter.FORBIDDEN_FAKE_SUCCESS))
    }

    @Test
    fun emptyNodesStillProduceStructuredContext() {
        val message = ScreenFailureContext.format(
            reason = "Неожиданное окно",
            packageName = null,
            nodes = emptyList(),
            recoverySteps = emptyList(),
        )
        assertTrue(message.contains("pkg=?"))
        assertTrue(message.contains("узлы=[пусто]"))
        assertTrue(message.contains("recovery=[(нет)]"))
    }
}
