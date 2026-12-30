package ru.vox.assistant.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlanRepositoryTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun repo(): PlanRepository = PlanRepository(File(tmp.root, "plan_tasks.json"))

    @Test
    fun crud_persistsAcrossReload() {
        val first = repo()
        val added = first.add(title = "Мама", details = "Написать маме", scheduledNote = "вечером")
        assertEquals(PlanTaskStatus.PLANNED, added.status)

        first.edit(idOrTitle = added.id, details = "Написать маме привет")
        assertTrue(first.delete("несуществующая") == false)

        val reloaded = repo()
        val found = reloaded.find(added.id)
        assertNotNull(found)
        assertEquals("Написать маме привет", found!!.details)
        assertEquals("вечером", found.scheduledNote)

        assertTrue(reloaded.delete(added.title))
        assertNull(repo().find(added.id))
    }

    @Test
    fun savePausedFromRun_andResume() {
        val repo = repo()
        val paused = repo.savePausedFromRun(
            instruction = "Отправь в Telegram маме привет",
            title = "Telegram мама",
            lastCompletedStep = "Открываю Telegram",
        )
        assertEquals(PlanTaskStatus.PAUSED, paused.status)
        assertEquals("Открываю Telegram", paused.lastCompletedStep)
        assertEquals(paused.id, repo.latestPaused()?.id)

        val resumed = repo.markInProgress(paused.id)
        assertEquals(PlanTaskStatus.IN_PROGRESS, resumed?.status)
        assertEquals(1, repo.activeOrPausedCount())
    }

    @Test
    fun formatListForTool_includesLastStep() {
        val repo = repo()
        repo.add(title = "Завтра", details = "Позвонить")
        repo.savePausedFromRun(
            instruction = "Написать",
            title = "Пауза",
            lastCompletedStep = "Ввожу текст",
        )
        val text = repo.formatListForTool()
        assertTrue(text.contains("Завтра"))
        assertTrue(text.contains("последний шаг: Ввожу текст"))
    }

    @Test
    fun orphanedInProgress_recoveredToPausedOnReload() {
        val file = File(tmp.root, "plan_tasks.json")
        val first = PlanRepository(file)
        val active = first.add(
            title = "Время",
            details = "Скажи сколько сейчас времени",
            status = PlanTaskStatus.IN_PROGRESS,
        )
        assertEquals(PlanTaskStatus.IN_PROGRESS, active.status)

        val reloaded = PlanRepository(file)
        val found = reloaded.find(active.id)
        assertNotNull(found)
        assertEquals(PlanTaskStatus.PAUSED, found!!.status)
        assertTrue(
            found.lastCompletedStep!!.contains(PlanRepository.ORPHAN_RESTART_NOTE),
        )
    }
}
