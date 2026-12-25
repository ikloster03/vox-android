package ru.vox.core.debug

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfCheckRedactorTest {

    @Test
    fun redactsPhoneEmailAndSkKey() {
        val dirty = buildString {
            appendLine("user called +7 (916) 123-45-67")
            appendLine("email=ivan.petrov@example.com")
            appendLine("api_key=sk-live-abc123XYZ999")
            appendLine("Authorization: Bearer sk-proj-supersecret")
        }
        val out = SelfCheckRedactor.redact(dirty)
        assertFalse(out.contains("916"))
        assertFalse(out.contains("123-45-67"))
        assertFalse(out.contains("ivan.petrov@example.com"))
        assertFalse(out.contains("sk-live-abc123XYZ999"))
        assertFalse(out.contains("sk-proj-supersecret"))
        assertTrue(out.contains("[REDACTED") || out.contains("***") || out.contains("sk-[REDACTED]"))
    }

    @Test
    fun redactsUrlsToHostOnly() {
        val dirty =
            "opened https://example.com/user/ivan?token=abc123&phone=79001234567 path=/private"
        val out = SelfCheckRedactor.redact(dirty)
        assertFalse(out.contains("ivan"))
        assertFalse(out.contains("token=abc123"))
        assertFalse(out.contains("79001234567"))
        assertTrue(out.contains("https://example.com/[REDACTED]") || out.contains("example.com"))
    }

    @Test
    fun redactsIpAndUserPaths() {
        val dirty =
            "peer=192.168.1.42 path=/storage/emulated/0/Download/notes.txt also /data/data/ru.vox.assistant/files/memory.json"
        val out = SelfCheckRedactor.redact(dirty)
        assertFalse(out.contains("192.168.1.42"))
        assertFalse(out.contains("/storage/emulated"))
        assertFalse(out.contains("/data/data/ru.vox.assistant"))
        assertTrue(out.contains("[REDACTED_IP]"))
        assertTrue(out.contains("[REDACTED_PATH]"))
    }

    @Test
    fun redactsMemoryChatAndQuotedPersonalText() {
        val dirty = buildString {
            appendLine("fact: Пользователя зовут Иван")
            appendLine("recipe: Открыть Telegram маме")
            appendLine("user: Позвони Марии завтра в 10")
            appendLine("""overlay label="Иван открыл WhatsApp"""")
            appendLine("contact: Мария Иванова")
        }
        val out = SelfCheckRedactor.redact(dirty)
        assertFalse(out.contains("Иван"))
        assertFalse(out.contains("Марии"))
        assertFalse(out.contains("Мария Иванова"))
        assertFalse(out.contains("Telegram маме"))
        assertTrue(out.contains("[REDACTED_MEMORY]") || out.contains("[REDACTED]"))
        assertTrue(out.contains("[REDACTED_CHAT]") || out.contains("[REDACTED_RECIPE]"))
    }

    @Test
    fun keepsTechnicalDiagnosticsReadable() {
        val clean = buildString {
            appendLine("I/SelfCheck: overlay probe PASS durationMs=42")
            appendLine("targetPkg=com.android.settings nodesCount=128 windowsCount=2 settled=true")
            appendLine("provider=deepseek model=deepseek-chat configured=yes")
            appendLine("service=NOT_ACTIVE package=ru.vox.assistant")
            appendLine("java.lang.IllegalStateException: boom")
            appendLine("\tat ru.vox.assistant.data.selfcheck.SelfCheckRunner.run(SelfCheckRunner.kt:10)")
        }
        val out = SelfCheckRedactor.redact(clean)
        assertTrue(out.contains("overlay probe PASS"))
        assertTrue(out.contains("com.android.settings"))
        assertTrue(out.contains("nodesCount=128"))
        assertTrue(out.contains("deepseek-chat"))
        assertTrue(out.contains("service=NOT_ACTIVE"))
        assertTrue(out.contains("IllegalStateException"))
        assertTrue(out.contains("SelfCheckRunner"))
    }

    @Test
    fun looksPersonalQuote_detectsConversationalButNotPackages() {
        assertTrue(SelfCheckRedactor.looksPersonalQuote("Позвони маме"))
        assertTrue(SelfCheckRedactor.looksPersonalQuote("Call mom tomorrow"))
        assertFalse(SelfCheckRedactor.looksPersonalQuote("ru.vox.assistant"))
        assertFalse(SelfCheckRedactor.looksPersonalQuote("PASS"))
        assertFalse(SelfCheckRedactor.looksPersonalQuote("com.android.settings"))
    }
}
