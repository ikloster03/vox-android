package ru.vox.assistant.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailComposerTest {

    @Test
    fun draft_mailtoSpecWithExtrasAndPackage() {
        val draft = EmailComposer.draft(
            to = "a@b.com",
            subject = "Hello",
            body = "World",
            preferredPackageName = "com.google.android.gm",
        )
        assertNotNull(draft)
        assertEquals("a@b.com", draft!!.to)
        assertEquals("Hello", draft.subject)
        assertEquals("World", draft.body)
        assertEquals("com.google.android.gm", draft.packageName)
        assertEquals(EmailComposer.ACTION_SENDTO, draft.action)
        assertEquals("mailto:", draft.dataUri)
        assertTrue(draft.newTask)
    }

    @Test
    fun draft_omitsBlankOptionalFields() {
        val draft = EmailComposer.draft(to = "x@y.z", subject = "  ", body = null)
        assertNotNull(draft)
        assertEquals("x@y.z", draft!!.to)
        assertNull(draft.subject)
        assertNull(draft.body)
        assertNull(draft.packageName)
    }

    @Test
    fun draft_rejectsBlankTo() {
        assertNull(EmailComposer.draft(to = "  "))
    }
}
