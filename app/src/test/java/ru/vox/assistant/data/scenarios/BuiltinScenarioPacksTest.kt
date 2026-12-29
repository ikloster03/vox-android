package ru.vox.assistant.data.scenarios

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.defaultapps.DefaultAppCategory

class BuiltinScenarioPacksTest {

    private val positiveForbidden = listOf(
        Regex("""(?<!не\s)отправь сообщение"""),
        Regex("""(?<!не\s)отправить сообщение"""),
        Regex("""(?<!do not\s)(?<!don't\s)send the message"""),
        Regex("""(?<!do not\s)(?<!don't\s)send email"""),
        Regex("""(?<!do not\s)(?<!don't\s)place a call"""),
        Regex("""(?<!не\s)позвони"""),
        Regex("""(?<!не\s)купи\b"""),
        Regex("""(?<!do not\s)(?<!don't\s)purchase\b"""),
        Regex("""(?<!не\s)опубликуй"""),
        Regex("""(?<!do not\s)(?<!don't\s)post publicly"""),
    )

    @Test
    fun ids_areUnique() {
        val ids = BuiltinScenarioPacks.all().map { it.id }
        assertEquals(ids.toSet().size, ids.size)
    }

    @Test
    fun clocksPack_hasRequiredIds() {
        val ids = BuiltinScenarioPacks.clocks().map { it.id }.toSet()
        assertTrue(ids.contains("clocks.alarm.create"))
        assertTrue(ids.contains("clocks.alarm.edit"))
        assertTrue(ids.contains("clocks.alarm.disable"))
        assertTrue(ids.contains("clocks.alarm.enable"))
        assertTrue(ids.contains("clocks.alarm.delete"))
        assertTrue(ids.contains("clocks.timer.start"))
        assertTrue(ids.contains("clocks.timer.stop"))
        assertTrue(ids.contains("clocks.stopwatch.start"))
        assertTrue(ids.contains("clocks.stopwatch.stop"))
        assertTrue(ids.contains("clocks.worldclock.add_city"))
        assertTrue(ids.contains("clocks.worldclock.remove_city"))
    }

    @Test
    fun noSendingOrCallingBuiltins() {
        for (def in BuiltinScenarioPacks.all()) {
            val blob = (def.prompt + "\n" + def.promptEn).lowercase()
            for (pattern in positiveForbidden) {
                assertFalse(
                    "builtin ${def.id} matches forbidden $pattern",
                    pattern.containsMatchIn(blob),
                )
            }
        }
    }

    @Test
    fun everyCategoryHasScenariosAndReferencesResolve() {
        val all = BuiltinScenarioPacks.all()
        for (category in DefaultAppCategory.entries) {
            assertTrue(category.id, all.any { it.categoryId == category.id })
        }
        for (def in all) {
            assertTrue(def.id, DefaultAppCategory.fromId(def.categoryId) != null)
            assertTrue(def.id, def.steps.isNotEmpty())
            def.cleanupScenarioId?.let { assertTrue(it, BuiltinScenarioPacks.byId(it) != null) }
            def.requiresScenarioId?.let { req ->
                assertTrue(req, all.indexOfFirst { it.id == req } in 0 until all.indexOf(def))
            }
            if (def.mutating) {
                assertTrue(def.id, def.cleanupScenarioId != null || def.requiresScenarioId != null)
            }
        }
    }

    @Test
    fun alarmDelete_targetsOnlyVoxTestLabel() {
        val delete = BuiltinScenarioPacks.all().first { it.id == "clocks.alarm.delete" }
        assertEquals(BuiltinScenarioPacks.VOX_TEST_LABEL, delete.deletesArtifactLabel)
        assertTrue(delete.prompt.contains(BuiltinScenarioPacks.VOX_TEST_LABEL))
    }
}
