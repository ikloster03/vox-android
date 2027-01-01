package ru.vox.assistant

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.RecipeProgress
import ru.vox.assistant.data.RecipeProgressPort

class DevicePortsTest {
    @Test
    fun navigationPreservesRoutesFlagsAndBanner() {
        val launches = mutableListOf<Triple<String, Int, String?>>()
        val navigation = DeviceNavigation { route, flags, banner ->
            launches.add(Triple(route, flags, banner))
        }
        assertTrue(navigation.selfCheck())
        assertTrue(navigation.explorer("Готово"))
        val common = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        assertEquals(
            listOf(
                Triple("self_check", common or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT, null),
                Triple("app_explorer", common or Intent.FLAG_ACTIVITY_CLEAR_TOP, "Готово"),
            ),
            launches,
        )
        assertFalse(DeviceNavigation { _, _, _ -> false }.selfCheck())
    }

    @Test
    fun detachedHostReceivesNoFurtherSteps() {
        val steps = mutableListOf<String>()
        var host: RecipeProgress? = object : RecipeProgress {
            override fun isRunning() = true
            override fun report(type: String, description: String) {
                steps += "$type $description"
            }
        }
        val port = RecipeProgressPort { host }
        assertTrue(port.report("tap", "first"))
        host = null
        assertFalse(port.active())
        assertFalse(port.report("tap", "second"))
        assertEquals(listOf("tap first"), steps)
    }
}
