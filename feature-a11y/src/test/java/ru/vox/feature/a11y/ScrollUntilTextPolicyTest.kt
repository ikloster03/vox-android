package ru.vox.feature.a11y

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrollUntilTextPolicyTest {

    private fun snap(
        pkg: String,
        fingerprint: String,
        vararg texts: String,
    ): ScrollUntilSnapshot {
        val nodes = texts.mapIndexed { i, t ->
            ScreenDistiller.DistilledNode(id = i + 1, text = t, clickable = true, packageName = pkg)
        }
        val json = """[${nodes.joinToString(",") { """{"id":${it.id},"text":"${it.text}"}""" }}]"""
        return ScrollUntilSnapshot(
            packageName = pkg,
            nodes = nodes,
            screenJson = json,
            signature = ScreenSignature(pkg, fingerprint),
        )
    }

    @Test
    fun matchOnFirstScreen_zeroScrolls() = runBlocking {
        val result = ScrollUntilTextPolicy.scrollUntil(
            selector = UiNodeSelector(textContains = "Target"),
            read = { snap("com.app", "fp0", "Target") },
            scrollOnce = { error("should not scroll") },
        )
        assertTrue(result.matched)
        assertEquals(0, result.scrollsPerformed)
        assertEquals(1, result.matchedNodeId)
    }

    @Test
    fun matchAfterNScrolls() = runBlocking {
        var page = 0
        val pages = listOf(
            snap("com.app", "fp0", "A"),
            snap("com.app", "fp1", "B"),
            snap("com.app", "fp2", "Target"),
        )
        val result = ScrollUntilTextPolicy.scrollUntil(
            selector = UiNodeSelector(text = "Target"),
            maxScrolls = 5,
            read = { pages[page.coerceAtMost(pages.lastIndex)] },
            scrollOnce = {
                page++
                true
            },
        )
        assertTrue(result.matched)
        assertEquals(2, result.scrollsPerformed)
        assertEquals(1, result.matchedNodeId)
    }

    @Test
    fun stopAtEndOfList_whenScreenUnchanged() = runBlocking {
        var scrolls = 0
        val same = snap("com.app", "fp-same", "OnlyItem")
        val result = ScrollUntilTextPolicy.scrollUntil(
            selector = UiNodeSelector(text = "Missing"),
            maxScrolls = 5,
            read = { same },
            scrollOnce = {
                scrolls++
                true
            },
        )
        assertFalse(result.matched)
        assertTrue(result.endOfList)
        assertEquals(1, result.scrollsPerformed)
    }

    @Test
    fun pauseAbort() = runBlocking {
        var paused = false
        var page = 0
        val result = ScrollUntilTextPolicy.scrollUntil(
            selector = UiNodeSelector(text = "Z"),
            maxScrolls = 5,
            shouldAbort = { paused },
            read = {
                snap("com.app", "fp$page", "A")
            },
            scrollOnce = {
                page++
                paused = true
                true
            },
        )
        assertFalse(result.matched)
        assertTrue(result.aborted)
    }

    @Test
    fun clampMaxScrolls() {
        assertEquals(1, ScrollUntilTextPolicy.clampMaxScrolls(0))
        assertEquals(10, ScrollUntilTextPolicy.clampMaxScrolls(99))
        assertEquals(5, ScrollUntilTextPolicy.clampMaxScrolls(null))
    }
}
