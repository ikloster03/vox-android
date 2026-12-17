package ru.vox.assistant.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactMatcherTest {

    private val contacts = listOf(
        ContactMatcher.Contact("Мама", "+79001234567"),
        ContactMatcher.Contact("Папа", "+79007654321"),
        ContactMatcher.Contact("Жена", "+79005554433"),
        ContactMatcher.Contact("Надя", "+79001112233"),
        ContactMatcher.Contact("Александр", "+79009998877"),
    )

    @Test
    fun resolvesMameToMama() {
        val match = ContactMatcher.resolve("маме", contacts)
        assertNotNull(match)
        assertEquals("Мама", match!!.displayName)
    }

    @Test
    fun resolvesMamuToMama() {
        assertEquals("Мама", ContactMatcher.resolve("маму", contacts)!!.displayName)
    }

    @Test
    fun resolvesMamaExact() {
        assertEquals("Мама", ContactMatcher.resolve("мама", contacts)!!.displayName)
    }

    @Test
    fun resolvesPapeToPapa() {
        assertEquals("Папа", ContactMatcher.resolve("папе", contacts)!!.displayName)
    }

    @Test
    fun resolvesZheneToZhenaAndNadeToNadya() {
        assertEquals("Жена", ContactMatcher.resolve("жене", contacts)!!.displayName)
        assertEquals("Надя", ContactMatcher.resolve("наде", contacts)!!.displayName)
        assertEquals("Надя", ContactMatcher.resolve("наду", contacts)!!.displayName)
    }

    @Test
    fun resolvesPartialPrefix() {
        assertEquals("Александр", ContactMatcher.resolve("алекс", contacts)!!.displayName)
    }

    @Test
    fun phoneNumberPassthrough() {
        val match = ContactMatcher.resolve("+7 900 111-22-33", contacts)
        assertNotNull(match)
        assertTrue(ContactMatcher.looksLikePhoneNumber("+7 900 111-22-33"))
        assertEquals("+79001112233", match!!.phoneNumber)
    }

    @Test
    fun looksLikePhoneNumberDetection() {
        assertTrue(ContactMatcher.looksLikePhoneNumber("89001234567"))
        assertTrue(ContactMatcher.looksLikePhoneNumber("+79001234567"))
        assertFalse(ContactMatcher.looksLikePhoneNumber("мама"))
        assertFalse(ContactMatcher.looksLikePhoneNumber("12"))
    }
}
