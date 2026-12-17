package ru.vox.core.debug

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretRedactorTest {

    @Test
    fun redactsAuthorizationBearerHeader() {
        val out = SecretRedactor.redact("Authorization: Bearer sk-live-abc123XYZ")
        assertFalse(out.contains("sk-live-abc123XYZ"))
        assertTrue(out.contains("***"))
    }

    @Test
    fun redactsApiKeyAssignments() {
        val out = SecretRedactor.redact("""{"api_key":"my-secret-key","model":"gpt"}""")
        assertFalse(out.contains("my-secret-key"))
        assertTrue(out.contains("model"))
    }

    @Test
    fun leavesBenignTextUntouched() {
        val input = "HTTP 200 latency=42ms tools=[open_app]"
        assertEqualsSafe(input, SecretRedactor.redact(input))
    }

    private fun assertEqualsSafe(expected: String, actual: String) {
        org.junit.Assert.assertEquals(expected, actual)
    }
}
