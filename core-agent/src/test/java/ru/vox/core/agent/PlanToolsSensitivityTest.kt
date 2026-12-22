package ru.vox.core.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanToolsSensitivityTest {

    @Test
    fun planTools_sensitivityContract() {
        val registry = BuiltinTools.defaultRegistry()
        assertEquals(ToolSensitivity.SAFE, registry.get(BuiltinTools.LIST_PLAN_TASKS)!!.sensitivity)
        assertEquals(ToolSensitivity.SAFE, registry.get(BuiltinTools.ADD_PLAN_TASK)!!.sensitivity)
        assertEquals(ToolSensitivity.SAFE, registry.get(BuiltinTools.EDIT_PLAN_TASK)!!.sensitivity)
        assertEquals(ToolSensitivity.SENSITIVE, registry.get(BuiltinTools.DELETE_PLAN_TASK)!!.sensitivity)
        assertEquals(ToolSensitivity.SAFE, registry.get(BuiltinTools.PAUSE_CURRENT_TASK)!!.sensitivity)
        assertEquals(ToolSensitivity.SAFE, registry.get(BuiltinTools.GET_LAST_ACTION)!!.sensitivity)
        assertEquals(ToolSensitivity.SAFE, registry.get(BuiltinTools.RESUME_PLAN_TASK)!!.sensitivity)
    }

    @Test
    fun deletePlanTask_requiresConfirmation() {
        val delete = BuiltinTools.defaultRegistry().get(BuiltinTools.DELETE_PLAN_TASK)!!
        val guard = ConfirmationGuard()
        assertEquals(
            ConfirmationGuard.Decision.AWAIT_CONFIRMATION,
            guard.beforeExecute(delete, """{"id_or_title":"Мама"}""", "Удалить задачу"),
        )
    }

    @Test
    fun addAndList_executeWithoutConfirm(): Unit = runBlocking {
        var added = false
        val registry = BuiltinTools.defaultRegistry(
            addPlanTask = { title, details, _ ->
                added = true
                ToolResult.Ok("Добавил задачу в план: $title — $details")
            },
            listPlanTasks = {
                ToolResult.Ok("- [PAUSED] Мама: Написать · последний шаг: Открываю Telegram")
            },
        )
        val guard = ConfirmationGuard()
        val add = registry.get(BuiltinTools.ADD_PLAN_TASK)!!
        assertEquals(
            ConfirmationGuard.Decision.ALLOW,
            guard.beforeExecute(add, """{"title":"Мама","details":"Написать"}""", "add"),
        )
        val result = add.execute("""{"title":"Мама","details":"Написать"}""", ToolContext())
        assertTrue(result is ToolResult.Ok)
        assertTrue(added)

        val list = registry.get(BuiltinTools.LIST_PLAN_TASKS)!!.execute("{}", ToolContext())
        assertTrue((list as ToolResult.Ok).output.contains("последний шаг"))
    }

    @Test
    fun systemPromptMentionsPlanTools() {
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("list_plan_tasks"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("pause_current_task"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("resume_plan_task"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("get_last_action"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("delete_plan_task"))
    }
}
