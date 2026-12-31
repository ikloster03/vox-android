package ru.vox.assistant.mcp

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class McpServerStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun newStore(
        file: File = File(tmp.root, McpServerStore.FILE_NAME),
        secrets: McpSecrets = InMemoryMcpSecrets(),
    ) = runBlocking { McpServerStore(file, secrets).also { it.load() } }

    @Test
    fun secretsAreNotWrittenToJson() = runBlocking {
        val file = File(tmp.root, McpServerStore.FILE_NAME)
        val secrets = InMemoryMcpSecrets()
        val store = newStore(file, secrets)
        store.upsert(
            McpServerMeta("s1", "Docs", "https://docs.example.com/mcp"),
            token = "super-secret-token",
        )

        val text = file.readText()
        assertFalse(text.contains("super-secret-token"))
        assertTrue(text.contains("docs.example.com"))
        assertEquals("super-secret-token", store.tokenFor("s1"))

        val reloaded = newStore(file, secrets)
        assertEquals("Docs", reloaded.get("s1")!!.name)
    }

    @Test
    fun upsertWithNullTokenKeepsExistingAndBlankRemoves() = runBlocking {
        val store = newStore()
        val meta = McpServerMeta("s1", "Docs", "https://x")
        store.upsert(meta, token = "t")
        store.upsert(meta.copy(name = "Docs 2"), token = null)
        assertEquals("t", store.tokenFor("s1"))
        assertEquals(1, store.list().size)
        assertEquals("Docs 2", store.servers.value.single().name)
        store.upsert(meta, token = "")
        assertNull(store.tokenFor("s1"))
    }

    @Test
    fun diagnosticRowsExposeHostOnly() = runBlocking {
        val store = newStore()
        store.upsert(
            McpServerMeta(
                "s1",
                "Docs",
                "https://user:pass@docs.example.com:8443/mcp/v1?key=abc#frag",
            ),
            token = "tok-123",
        )
        store.updateCacheAfterProbe("s1", listOf(McpCachedTool("a"), McpCachedTool("b")))

        val row = store.diagnosticRows().single()
        assertEquals("Docs", row.name)
        assertEquals("https://docs.example.com:8443", row.host)
        assertEquals(McpStatus.CONNECTED, row.status)
        assertEquals(2, row.toolCount)
        val dump = row.toString()
        listOf("user", "pass", "key=abc", "frag", "tok-123", "/mcp").forEach {
            assertFalse("diagnostic leaked $it", dump.contains(it))
        }
    }

    @Test
    fun hostOnlyHandlesGarbage() {
        assertEquals("invalid-url", McpServerStore.hostOnly("not a url"))
        assertEquals("http://localhost", McpServerStore.hostOnly("http://localhost/mcp"))
    }

    @Test
    fun deleteClearsSecretAndEntry() = runBlocking {
        val file = File(tmp.root, McpServerStore.FILE_NAME)
        val secrets = InMemoryMcpSecrets()
        val store = newStore(file, secrets)
        store.upsert(McpServerMeta("s1", "Docs", "https://x"), token = "t")

        assertTrue(store.delete("s1"))
        assertNull(secrets.getToken("s1"))
        assertTrue(store.list().isEmpty())
        assertTrue(newStore(file, secrets).list().isEmpty())
        assertFalse(store.delete("s1"))
    }

    @Test
    fun setEnabledAndProbeErrorKeepCache() = runBlocking {
        val store = newStore()
        store.upsert(McpServerMeta("s1", "Docs", "https://x"))
        store.updateCacheAfterProbe("s1", listOf(McpCachedTool("a")), nowMs = 10)
        store.updateCacheAfterProbe("s1", null, "HTTP 401: unauthorized", nowMs = 20)

        val afterError = store.get("s1")!!
        assertEquals(McpStatus.ERROR, afterError.lastStatus)
        assertEquals("HTTP 401: unauthorized", afterError.lastError)
        assertEquals(1, afterError.cachedTools.size)
        assertEquals(20L, afterError.lastCheckedAt)

        store.setEnabled("s1", false)
        assertEquals(McpStatus.DISABLED, store.get("s1")!!.lastStatus)
        assertTrue(store.enabledServers().isEmpty())
        store.setEnabled("s1", true)
        assertEquals(1, store.enabledServers().size)
    }

    @Test
    fun corruptFileKeepsServersAndTokensUntilRetry() = runBlocking {
        val file = File(tmp.root, McpServerStore.FILE_NAME)
        val store = newStore(file)
        val server = McpServerMeta("one", "One", "https://example.com")
        store.upsert(server, token = "keep")
        val original = file.readText()
        file.writeText("{oops")
        store.load()
        assertTrue(store.loadState.value is ru.vox.core.data.storage.StorageLoadState.Failed)
        assertEquals("one", store.list().single().id)
        assertTrue(runCatching { store.delete("one") }.isFailure)
        assertEquals("keep", store.tokenFor("one"))
        assertEquals("{oops", file.readText())
        file.writeText(original)
        store.load()
        assertTrue(store.delete("one"))
    }
}
