package ru.vox.assistant.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlanLookupDisambiguationTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun repo(): PlanRepository =
        PlanRepository(File(tmp.root, PlanRepository.FILE_NAME))

    @Test
    fun kupit_matchesTwoTitles_isAmbiguous_mutationsUntouched() {
        val repository = repo()
        val a = repository.add(title = "Купить молоко", details = "в магазине").requireOk()
        val b = repository.add(title = "Купить билеты", details = "на поезд").requireOk()

        val looked = repository.lookup("купить")
        assertTrue(looked is PlanLookupResult.Ambiguous)
        val ids = (looked as PlanLookupResult.Ambiguous).candidates.map { it.id }.toSet()
        assertEquals(setOf(a.id, b.id), ids)

        assertTrue(repository.delete("купить") is PlanMutationResult.NotFound)
        assertEquals(2, repository.list().size)
        assertTrue(repository.edit("купить", title = "X") is PlanMutationResult.NotFound)
        assertEquals("Купить молоко", repository.find(a.id)!!.title)
        assertEquals("Купить билеты", repository.find(b.id)!!.title)
    }

    @Test
    fun identicalTitles_areAmbiguous() {
        val repository = repo()
        repository.add(title = "Одинаковая", details = "первая", nowMs = 1).requireOk()
        repository.add(title = "Одинаковая", details = "вторая", nowMs = 2).requireOk()
        val looked = repository.lookup("Одинаковая")
        assertTrue(looked is PlanLookupResult.Ambiguous)
        assertEquals(2, (looked as PlanLookupResult.Ambiguous).candidates.size)
    }

    @Test
    fun detailsOnlyPartial_unique() {
        val repository = repo()
        val task = repository.add(title = "Поручение", details = "купить хлеб вечером").requireOk()
        repository.add(title = "Другое", details = "позвонить").requireOk()
        val looked = repository.lookup("купить хлеб")
        assertTrue(looked is PlanLookupResult.Unique)
        assertEquals(task.id, (looked as PlanLookupResult.Unique).task.id)
    }

    @Test
    fun goneId_cannotBeResolvedAsTitleOrDetails() {
        val store = repo()
        val selected = store.add("Купить молоко", "магазин").requireOk()
        store.delete(selected.id).requireOk()
        val replacement = store.add(selected.id, "другая задача").requireOk()
        assertEquals(PlanLookupResult.NotFound, store.lookup(selected.id))
        store.edit(replacement.id, title = "Другая", details = "архив ${selected.id}").requireOk()
        assertEquals(PlanLookupResult.NotFound, store.lookup(selected.id))
    }

    @Test
    fun exactId_winsOverTitle() {
        val repository = repo()
        val task = repository.add(title = "A", details = "d").requireOk()
        repository.add(title = task.id, details = "spoof").requireOk()
        val looked = repository.lookup(task.id)
        assertTrue(looked is PlanLookupResult.Unique)
        assertEquals(task.id, (looked as PlanLookupResult.Unique).task.id)
        assertEquals("A", looked.task.title)
    }

    @Test
    fun exactTitle_notConfusedWithLongerSubstringTitle() {
        val repository = repo()
        val short = repository.add(title = "Купить", details = "просто").requireOk()
        repository.add(title = "Купить молоко", details = "ещё").requireOk()
        val looked = repository.lookup("Купить")
        assertTrue(looked is PlanLookupResult.Unique)
        assertEquals(short.id, (looked as PlanLookupResult.Unique).task.id)
    }

    @Test
    fun deleteWithConsent_staleWhenTitleRenamed() {
        val repository = repo()
        val task = repository.add(title = "Старое", details = "текст").requireOk()
        val consent = PlanConsentSnapshot.of(task)
        repository.edit(id = task.id, title = "Новое").requireOk()
        assertTrue(repository.delete(task.id, consent) is PlanMutationResult.Stale)
        assertEquals("Новое", repository.find(task.id)!!.title)
    }

    @Test
    fun deleteWithConsent_okWhenOnlyStatusChanged() {
        val repository = repo()
        val task = repository.add(title = "T", details = "D").requireOk()
        val consent = PlanConsentSnapshot.of(task)
        repository.markInProgress(task.id).requireOk()
        assertTrue(repository.delete(task.id, consent).isOk)
        assertTrue(repository.list().isEmpty())
    }

    @Test
    fun deleteWithConsent_notFoundWhenReplacedBySameTitle() {
        val repository = repo()
        val first = repository.add(title = "Цель", details = "старая").requireOk()
        val consent = PlanConsentSnapshot.of(first)
        repository.delete(first.id).requireOk()
        val twin = repository.add(title = "Цель", details = "новая").requireOk()
        assertTrue(repository.delete(consent.id, consent) is PlanMutationResult.NotFound)
        assertEquals(twin.id, repository.list().single().id)
        assertEquals("новая", repository.find(twin.id)!!.details)
    }

    @Test
    fun find_isExactIdOnly() {
        val repository = repo()
        val task = repository.add(title = "Заголовок", details = "детали").requireOk()
        assertEquals(task.id, repository.find(task.id)?.id)
        assertEquals(null, repository.find("Заголовок"))
        assertEquals(null, repository.find("детал"))
    }

    @Test
    fun lookup_excludesCurrentRunFromFuzzyMatch_keepsExactId() {
        val repository = repo()
        val real = repository.add(title = "Купить молоко", details = "магазин").requireOk()
        val command = repository.add(
            title = "удали молоко",
            details = "удали молоко",
            status = PlanTaskStatus.IN_PROGRESS,
        ).requireOk()
        val looked = repository.lookup("молоко", excludeFuzzyIds = setOf(command.id))
        assertTrue(looked is PlanLookupResult.Unique)
        assertEquals(real.id, (looked as PlanLookupResult.Unique).task.id)
        val byId = repository.lookup(command.id, excludeFuzzyIds = setOf(command.id))
        assertTrue(byId is PlanLookupResult.Unique)
        assertEquals(command.id, (byId as PlanLookupResult.Unique).task.id)
    }

    @Test
    fun lookup_prefersUnfinishedOverFinishedCommandRow() {
        val repository = repo()
        repository.add(
            title = "удали молоко",
            details = "удали молоко",
            status = PlanTaskStatus.COMPLETED,
        ).requireOk()
        val open = repository.add(title = "Купить молоко", details = "магазин").requireOk()
        val looked = repository.lookup("молоко")
        assertTrue(looked is PlanLookupResult.Unique)
        assertEquals(open.id, (looked as PlanLookupResult.Unique).task.id)
    }
}
