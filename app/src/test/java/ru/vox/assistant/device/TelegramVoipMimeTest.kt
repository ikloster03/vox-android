package ru.vox.assistant.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelegramVoipMimeTest {

    @Test
    fun recognizesPlayAndWebVoiceAndVideoMimes() {
        assertTrue(
            TelegramVoipMime.isTelegramCallMime(
                "vnd.android.cursor.item/vnd.org.telegram.messenger.android.call",
            ),
        )
        assertTrue(
            TelegramVoipMime.isTelegramCallMime(
                "vnd.android.cursor.item/vnd.org.telegram.messenger.web.android.call",
            ),
        )
        assertTrue(
            TelegramVoipMime.isTelegramCallMime(
                "vnd.android.cursor.item/vnd.org.telegram.messenger.android.call.video",
            ),
        )
        assertTrue(
            TelegramVoipMime.isTelegramCallMime(
                "vnd.android.cursor.item/vnd.org.telegram.messenger.web.android.call.video",
            ),
        )
        assertFalse(
            TelegramVoipMime.isTelegramCallMime(
                "vnd.android.cursor.item/vnd.org.telegram.messenger.android.profile",
            ),
        )
        assertFalse(TelegramVoipMime.isTelegramCallMime("vnd.android.cursor.item/phone_v2"))
    }

    @Test
    fun prefersWebVoiceOverVideoAndOverPlayWhenPresent() {
        val selected = TelegramVoipMime.selectPreferred(
            listOf(
                "vnd.android.cursor.item/vnd.org.telegram.messenger.android.call.video",
                "vnd.android.cursor.item/vnd.org.telegram.messenger.web.android.call",
                "vnd.android.cursor.item/vnd.org.telegram.messenger.android.call",
            ),
        )
        assertEquals(
            "vnd.android.cursor.item/vnd.org.telegram.messenger.web.android.call",
            selected,
        )
    }

    @Test
    fun prefersPlayVoiceWhenWebAbsent() {
        val selected = TelegramVoipMime.selectPreferred(
            listOf(
                "vnd.android.cursor.item/vnd.org.telegram.messenger.android.call.video",
                "vnd.android.cursor.item/vnd.org.telegram.messenger.android.call",
            ),
        )
        assertEquals(
            "vnd.android.cursor.item/vnd.org.telegram.messenger.android.call",
            selected,
        )
    }

    @Test
    fun fallsBackToVideoWhenOnlyVideoPresent() {
        val selected = TelegramVoipMime.selectPreferred(
            listOf(
                "vnd.android.cursor.item/vnd.org.telegram.messenger.web.android.call.video",
            ),
        )
        assertEquals(
            "vnd.android.cursor.item/vnd.org.telegram.messenger.web.android.call.video",
            selected,
        )
    }

    @Test
    fun returnsNullWhenNoTelegramCallMimes() {
        assertNull(
            TelegramVoipMime.selectPreferred(
                listOf("vnd.android.cursor.item/phone_v2", "text/plain"),
            ),
        )
    }
}

class MemoryContactResolverTest {

    @Test
    fun expandsWifeQueryUsingMemoryFact() {
        val candidates = MemoryContactResolver.expandQueryCandidates(
            "жене",
            listOf("моя жена — Надя"),
        )
        assertTrue(candidates.contains("жене"))
        assertTrue(candidates.any { it.equals("Надя", ignoreCase = true) })
    }

    @Test
    fun expandsMamaQueryUsingMemoryFact() {
        val candidates = MemoryContactResolver.expandQueryCandidates(
            "маме",
            listOf("мама: Ольга"),
        )
        assertTrue(candidates.any { it.equals("Ольга", ignoreCase = true) })
    }

    @Test
    fun keepsOriginalWhenNoMatchingFact() {
        val candidates = MemoryContactResolver.expandQueryCandidates(
            "Сергей",
            listOf("моя жена — Надя"),
        )
        assertEquals(listOf("Сергей"), candidates)
    }
}

class TelegramCallerMessagesTest {

    @Test
    fun uiFollowupNeverClaimsDoneOrSent() {
        val message = TelegramCaller.uiFollowupMessage(
            "жене",
            "Прямой Telegram-звонок через контакты не найден.",
        )
        val lower = message.lowercase()
        assertTrue(message.contains("Telegram открыт"))
        assertTrue(message.contains("продолжи шаги") || message.contains("Продолжи шаги"))
        assertTrue(lower.contains("read_screen"))
        assertFalse(lower.contains("сообщение отправлено"))
        assertTrue(lower.contains("не говори"))
    }
}
