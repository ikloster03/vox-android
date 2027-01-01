package ru.vox.assistant.data

import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.core.llm.ChatMessage
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmRequest
import ru.vox.core.llm.LlmResponse
import ru.vox.core.llm.LlmResult

class AutoFactExtractorTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun memory(): ChatMemoryStore {
        val dir = tmp.newFolder("mem")
        return ChatMemoryStore(
            historyFile = File(dir, ChatMemoryStore.HISTORY_FILE_NAME),
            memoryFile = File(dir, ChatMemoryStore.MEMORY_FILE_NAME),
        )
    }

    @Test
    fun parseOps_addUpdateDelete() {
        val extractor = AutoFactExtractor(memory = memory(), llmProvider = { FakeLlm("{}") })
        val ops = extractor.parseOpsJson(
            """
            {
              "ops": [
                {"op":"add","text":"жена Надя","category":"PEOPLE"},
                {"op":"update","id":"f1","text":"любимый цвет зелёный","category":"PREFERENCES"},
                {"op":"delete","id":"f2"}
              ]
            }
            """.trimIndent(),
        )
        assertEquals(3, ops.size)
        assertTrue(ops[0] is FactOp.Add)
        assertTrue(ops[1] is FactOp.Update)
        assertTrue(ops[2] is FactOp.Delete)
    }

    @Test
    fun parseOps_emptyAndMalformed_returnEmpty() {
        val extractor = AutoFactExtractor(memory = memory(), llmProvider = { FakeLlm("{}") })
        assertTrue(extractor.parseOpsJson("""{"ops":[]}""").isEmpty())
        assertTrue(extractor.parseOpsJson("not-json").isEmpty())
        assertTrue(extractor.parseOpsJson("").isEmpty())
        assertTrue(
            extractor.parseOpsJson(
                """```json
                {"ops":[{"op":"add","text":"кот Барсик","category":"PEOPLE"}]}
                ```
                """.trimIndent(),
            ).isNotEmpty(),
        )
    }

    @Test
    fun applyOps_addUpdateDelete_andFiltersTransient() = runBlocking {
        val store = memory()
        val existing = store.addFact("цвет синий", createdAt = 1L)
        val extractor = AutoFactExtractor(memory = store, llmProvider = { FakeLlm("{}") })

        val applied = extractor.applyOps(
            listOf(
                FactOp.Add("жена Надя", MemoryFactCategory.PEOPLE),
                FactOp.Add("поставь таймер на 5 минут", MemoryFactCategory.OTHER),
                FactOp.Update(existing.id, "любимый цвет зелёный", MemoryFactCategory.PREFERENCES),
                FactOp.Delete("missing"),
            ),
        )
        assertEquals(2, applied)
        assertEquals(2, store.facts.value.size)
        assertTrue(
            store.facts.value.any {
                it.text == "жена Надя" &&
                    it.source == MemoryFactSource.AUTO
            },
        )
        assertEquals("любимый цвет зелёный", store.facts.value.first { it.id == existing.id }.text)
    }

    @Test
    fun extractAndApply_skipsLocalStubAndTechnical() = runBlocking {
        val store = memory()
        val stubExtractor = AutoFactExtractor(
            memory = store,
            llmProvider = {
                FakeLlm(
                    id = "local-stub",
                    body = """{"ops":[{"op":"add","text":"x","category":"OTHER"}]}""",
                )
            },
        )
        assertEquals(
            ExtractOutcome.Skipped,
            stubExtractor.extractAndApply("привет", "здравствуйте"),
        )
        assertTrue(store.facts.value.isEmpty())

        val cloud = AutoFactExtractor(
            memory = store,
            llmProvider = {
                FakeLlm(
                    """{"ops":[{"op":"add","text":"предпочитаю тихий режим","category":"PREFERENCES"}]}""",
                )
            },
        )
        assertTrue(cloud.shouldRun("Запомни: я люблю тишину", "Хорошо, запомню."))
        assertFalse(cloud.shouldRun("", "ok"))
        assertFalse(cloud.shouldRun("hi", "Ошибка: boom"))

        val outcome = cloud.extractAndApply(
            userText = "Запомни: я люблю тишину",
            assistantText = "Хорошо, запомню.",
        )
        assertTrue(outcome is ExtractOutcome.Applied)
        assertEquals(1, store.facts.value.size)
        assertEquals(MemoryFactSource.AUTO, store.facts.value.single().source)
    }

    @Test
    fun extractAndApply_skipWhenLlmReturnsEmptyOps() = runBlocking {
        val store = memory()
        val extractor = AutoFactExtractor(
            memory = store,
            llmProvider = { FakeLlm("""{"ops":[]}""") },
        )
        assertEquals(
            ExtractOutcome.Skipped,
            extractor.extractAndApply("какая погода", "В Москве ясно."),
        )
        assertTrue(store.facts.value.isEmpty())
    }

    @Test
    fun extractAndApply_toleratesLlmFailure() = runBlocking {
        val store = memory()
        val extractor = AutoFactExtractor(
            memory = store,
            llmProvider = { FakeLlm(fail = true) },
        )
        assertEquals(
            ExtractOutcome.Skipped,
            extractor.extractAndApply("жена Надя", "Запомнила."),
        )
        assertTrue(store.facts.value.isEmpty())
    }

    @Test
    fun looksTransient_filtersOneShotCommands() {
        assertTrue(AutoFactExtractor.looksTransient("поставь таймер на 10 минут"))
        assertTrue(AutoFactExtractor.looksTransient("какая погода в Москве"))
        assertFalse(AutoFactExtractor.looksTransient("моя жена Надя"))
    }

    private class FakeLlm(
        private val body: String = "{}",
        override val id: String = "deepseek",
        private val fail: Boolean = false,
    ) : LlmProvider {
        override suspend fun complete(request: LlmRequest): LlmResult {
            if (fail) return LlmResult.Failure("network", isNetworkError = true)
            return LlmResult.Success(
                LlmResponse(
                    message = ChatMessage(role = "assistant", content = body),
                    rawContent = body,
                ),
            )
        }
    }
}
