package ru.vox.assistant.device

import org.junit.Assert.assertEquals
import org.junit.Test

class OpenAppMessagesTest {

    @Test
    fun displayName_prefersNonBlankLabel() {
        assertEquals("Контакты", OpenAppMessages.displayName("Контакты", "com.android.contacts"))
        assertEquals("Контакты", OpenAppMessages.displayName("  Контакты  ", "com.android.contacts"))
    }

    @Test
    fun displayName_fallsBackToPackageWhenLabelBlank() {
        assertEquals("com.android.contacts", OpenAppMessages.displayName(null, "com.android.contacts"))
        assertEquals("com.android.contacts", OpenAppMessages.displayName("", "com.android.contacts"))
        assertEquals("com.android.contacts", OpenAppMessages.displayName("   ", "com.android.contacts"))
    }

    @Test
    fun opened_usesHumanReadableName() {
        assertEquals("Открыто: Контакты", OpenAppMessages.opened("Контакты"))
        assertEquals(
            "Открыто: com.android.contacts",
            OpenAppMessages.opened("com.android.contacts"),
        )
    }

    @Test
    fun failedAndNotFound() {
        assertEquals("Не удалось открыть: Контакты", OpenAppMessages.failed("Контакты"))
        assertEquals("Приложение не найдено: телеграм", OpenAppMessages.notFound("телеграм"))
        assertEquals("Пустое имя приложения", OpenAppMessages.emptyQuery())
    }
}
