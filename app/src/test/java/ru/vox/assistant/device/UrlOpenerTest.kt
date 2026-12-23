package ru.vox.assistant.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlOpenerTest {

    @Test
    fun draft_normalizesHttpsAndKeepsPreferredPackage() {
        val draft = UrlOpener.draft(
            url = "example.com/path",
            preferredPackageName = "com.android.chrome",
        )
        assertNotNull(draft)
        assertEquals("https://example.com/path", draft!!.url)
        assertEquals("com.android.chrome", draft.packageName)
        assertTrue(draft.browsable)
        assertTrue(draft.newTask)
    }

    @Test
    fun draft_keepsFullHttpUrl() {
        val draft = UrlOpener.draft("http://example.org")
        assertNotNull(draft)
        assertEquals("http://example.org", draft!!.url)
        assertNull(draft.packageName)
    }

    @Test
    fun draft_rejectsBlankAndNonHttpSchemes() {
        assertNull(UrlOpener.draft("  "))
        assertNull(UrlOpener.draft("ftp://example.com"))
        assertNull(UrlOpener.draft("notaurl"))
    }

    @Test
    fun normalizeUrl_requiresHostWithDot() {
        assertNull(UrlOpener.normalizeUrl("localhost"))
        assertEquals("https://www.yandex.ru", UrlOpener.normalizeUrl("www.yandex.ru"))
    }

    @Test
    fun draft_setsBrowsableNewTaskAndPreferredPackage() {
        val spec = UrlOpener.draft(
            url = "https://example.com",
            preferredPackageName = "com.vivaldi.browser",
        )
        assertNotNull(spec)
        assertEquals("https://example.com", spec!!.url)
        assertEquals("com.vivaldi.browser", spec.packageName)
        assertEquals(UrlOpener.ACTION_VIEW, spec.action)
        assertTrue(spec.browsable)
        assertTrue(spec.newTask)
    }
}
