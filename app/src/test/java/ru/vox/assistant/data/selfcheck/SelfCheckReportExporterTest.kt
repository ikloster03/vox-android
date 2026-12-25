package ru.vox.assistant.data.selfcheck

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.core.debug.SelfCheckItem
import ru.vox.core.debug.SelfCheckReportHeader
import ru.vox.core.debug.SelfCheckStatus

class SelfCheckReportExporterTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun write_producesAnonymizedFileInSharedDir() {
        val header = SelfCheckReportHeader(
            versionName = "1.0.0",
            versionCode = 1,
            androidRelease = "16",
            sdkInt = 36,
            manufacturer = "Xiaomi",
            model = "Test",
            locale = "ru_RU",
            timezone = "Europe/Moscow",
            timestampIso = "2026-03-25T12:00:00+03:00",
        )
        val items = listOf(
            SelfCheckItem("memory", "Memory", SelfCheckStatus.PASS, 5, "facts=2 recipes=1"),
        )
        val dirtyLog = "user: Позвони +79001112233 api_key=sk-live-secret email=a@b.co"
        val file = SelfCheckReportExporter.write(
            cacheDir = tmp.root,
            header = header,
            items = items,
            logTail = dirtyLog,
            lastCrashSection = "--- Last crash ---\nboom\n",
            nowMs = 1_711_363_200_000L,
        )
        assertTrue(file.exists())
        assertTrue(file.parentFile!!.name == SelfCheckReportExporter.SHARED_SUBDIR)
        assertTrue(file.name.startsWith("vox-self-check-"))
        assertTrue(file.name.endsWith(".txt"))
        val body = file.readText()
        assertTrue(body.contains("Vox Self-Check Report"))
        assertTrue(body.contains("facts=2"))
        assertFalse(body.contains("sk-live-secret"))
        assertFalse(body.contains("+79001112233"))
        assertFalse(body.contains("Позвони"))
        assertFalse(body.contains("a@b.co"))
    }
}
