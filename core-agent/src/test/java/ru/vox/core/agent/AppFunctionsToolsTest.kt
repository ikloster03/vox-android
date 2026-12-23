package ru.vox.core.agent

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppFunctionsToolsTest {

    @Test
    fun registry_includesListAndExecute() {
        val names = AppFunctionsTools.tools().map { it.name }.toSet()
        assertTrue(names.contains(AppFunctionsTools.LIST_APP_FUNCTIONS))
        assertTrue(names.contains(AppFunctionsTools.EXECUTE_APP_FUNCTION))
    }

    @Test
    fun execute_invokesInjector() = runBlocking {
        var seen = ""
        val tools = AppFunctionsTools.tools(
            executeAppFunction = { pkg, functionId, params ->
                seen = "$pkg/$functionId/${params.orEmpty()}"
                ToolResult.Ok("ok")
            },
        )
        val tool = tools.first { it.name == AppFunctionsTools.EXECUTE_APP_FUNCTION }
        val result = tool.execute(
            """{"package_name":"com.example.notes","function_id":"createNote","parameters_json":"{\"title\":\"A\"}"}""",
            ToolContext(),
        )
        assertTrue(result is ToolResult.Ok)
        assertEquals("com.example.notes/createNote/{\"title\":\"A\"}", seen)
    }

    @Test
    fun formatter_describesAppFunctionTools() {
        assertEquals(
            "Показать приложения с AppFunctions",
            ToolCallFormatter.describeForUser(AppFunctionsTools.LIST_APP_FUNCTIONS, "{}"),
        )
        assertTrue(
            ToolCallFormatter.describeForUser(
                AppFunctionsTools.EXECUTE_APP_FUNCTION,
                """{"package_name":"com.example.notes","function_id":"createNote"}""",
            ).contains("createNote"),
        )
    }
}
