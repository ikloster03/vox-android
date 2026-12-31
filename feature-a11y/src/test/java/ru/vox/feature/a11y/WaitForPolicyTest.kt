package ru.vox.feature.a11y

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WaitForPolicyTest {

    private fun snap(
        pkg: String?,
        vararg texts: String,
    ): WaitForSnapshot {
        val nodes = texts.mapIndexed { i, t ->
            ScreenDistiller.DistilledNode(id = i + 1, text = t, clickable = true, packageName = pkg)
        }
        val json = """[${nodes.joinToString(",") { """{"id":${it.id},"text":"${it.text}","packageName":"$pkg"}""" }}]"""
        return WaitForSnapshot(pkg, nodes, json)
    }

    @Test
    fun immediateMatch() = runBlocking {
        val result = WaitForPolicy.await(
            selector = UiNodeSelector(textContains = "Ready"),
            timeoutMs = 2_000,
            read = { snap("com.app", "Ready") },
            delayMs = { error("should not poll on immediate match") },
            nowMs = { 0L },
        )
        assertTrue(result.matched)
        assertEquals(1, result.matchedNodeId)
        assertEquals(0L, result.elapsedMs)
    }

    @Test
    fun delayedMatch() = runBlocking {
        var now = 0L
        var polls = 0
        val result = WaitForPolicy.await(
            selector = UiNodeSelector(text = "Done"),
            timeoutMs = 5_000,
            pollMs = 200,
            read = {
                polls++
                if (polls >= 4) snap("com.app", "Done") else snap("com.app", "Loading")
            },
            delayMs = { ms -> now += ms },
            nowMs = { now },
        )
        assertTrue(result.matched)
        assertTrue(result.elapsedMs in 400L..1_200L)
        assertEquals(1, result.matchedNodeId)
    }

    @Test
    fun packageMatch() = runBlocking {
        var now = 0L
        var n = 0
        val result = WaitForPolicy.await(
            packageName = "com.target",
            timeoutMs = 3_000,
            pollMs = 200,
            read = {
                n++
                if (n >= 2) snap("com.target", "Home") else snap("com.launcher", "Home")
            },
            delayMs = { ms -> now += ms },
            nowMs = { now },
        )
        assertTrue(result.matched)
        assertEquals("com.target", result.packageName)
    }

    @Test
    fun timeout() = runBlocking {
        var now = 0L
        val result = WaitForPolicy.await(
            selector = UiNodeSelector(text = "Never"),
            timeoutMs = 800,
            pollMs = 200,
            read = { snap("com.app", "Other") },
            delayMs = { ms -> now += ms },
            nowMs = { now },
        )
        assertFalse(result.matched)
        assertTrue(result.elapsedMs >= 800L)
        assertFalse(result.aborted)
    }

    @Test
    fun pauseAbort() = runBlocking {
        var now = 0L
        var paused = false
        val result = WaitForPolicy.await(
            selector = UiNodeSelector(text = "X"),
            timeoutMs = 5_000,
            pollMs = 200,
            shouldAbort = { paused },
            read = { snap("com.app", "Y") },
            delayMs = { ms ->
                now += ms
                paused = true
            },
            nowMs = { now },
        )
        assertFalse(result.matched)
        assertTrue(result.aborted)
        assertTrue(result.elapsedMs < 5_000L)
    }

    @Test
    fun clampTimeout() {
        assertEquals(500L, WaitForPolicy.clampTimeoutMs(10))
        assertEquals(10_000L, WaitForPolicy.clampTimeoutMs(99_000))
        assertEquals(5_000L, WaitForPolicy.clampTimeoutMs(null))
    }
}
