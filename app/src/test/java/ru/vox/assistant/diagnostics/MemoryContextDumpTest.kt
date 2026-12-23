package ru.vox.assistant.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryContextDumpTest {

    @Test
    fun formatsFactsRecipesDefaultsAndRecentChatWithoutSecrets() {
        val dump = MemoryContextDump.format(
            MemoryContextDump.Snapshot(
                facts = listOf(
                    MemoryContextDump.FactRow(
                        source = "AUTO",
                        category = "PEOPLE",
                        text = "Жену зовут Надя",
                    ),
                    MemoryContextDump.FactRow(
                        source = "MANUAL",
                        category = "PREFERENCES",
                        text = "api_key=sk-should-redact-please",
                    ),
                ),
                recipes = listOf(
                    MemoryContextDump.RecipeRow(
                        title = "Будильник",
                        intentKey = "поставь будильник на {time}",
                        packageName = "com.android.deskclock",
                        stepCount = 3,
                        successCount = 2,
                        failCount = 1,
                        enabled = true,
                    ),
                ),
                defaultApps = listOf(
                    MemoryContextDump.DefaultAppRow(
                        categoryId = "clocks",
                        categoryLabel = "Time and clocks",
                        packageName = "com.android.deskclock",
                        appLabel = "Clock",
                    ),
                    MemoryContextDump.DefaultAppRow(
                        categoryId = "blood_glucose",
                        categoryLabel = "Blood glucose",
                        packageName = "com.example.glucose",
                        appLabel = "Glucose",
                    ),
                ),
                systemApis = listOf(
                    MemoryContextDump.SystemApiRow(
                        id = "contacts",
                        label = "Контакты",
                        enabled = true,
                        status = "working",
                    ),
                    MemoryContextDump.SystemApiRow(
                        id = "sms",
                        label = "SMS",
                        enabled = false,
                        status = "disabled",
                    ),
                ),
                mcpServers = listOf(
                    MemoryContextDump.McpServerRow(
                        name = "Singularity",
                        host = "https://mcp.example.com",
                        status = "connected",
                        toolCount = 12,
                    ),
                ),
                appFunctions = MemoryContextDump.AppFunctionsDump(
                    status = "unavailable",
                    sdkInt = 35,
                    managerAvailable = false,
                    permissionGranted = false,
                    packages = listOf("com.example.notes"),
                ),
                chatTurnCount = 42,
                llmContextWindow = 20,
                recentTurns = listOf(
                    MemoryContextDump.ChatTurnRow("user", "Поставь будильник на 16:30"),
                    MemoryContextDump.ChatTurnRow(
                        "assistant",
                        "Открыто: Часы\nclick 27",
                    ),
                ),
            ),
        )

        assertTrue(dump.startsWith("=== Vox memory & context dump ==="))
        assertTrue(dump.contains("(no API keys)"))
        assertTrue(dump.contains("Memory facts (2)"))
        assertTrue(dump.contains("[AUTO/PEOPLE]"))
        assertTrue(dump.contains("Жену зовут Надя"))
        assertTrue(dump.contains("Action recipes (1)"))
        assertTrue(dump.contains("trigger=поставь будильник на {time}"))
        assertTrue(dump.contains("pkg=com.android.deskclock"))
        assertTrue(dump.contains("steps=3"))
        assertTrue(dump.contains("ok=2"))
        assertTrue(dump.contains("fail=1"))
        assertTrue(dump.contains("enabled"))
        assertTrue(dump.contains("Default apps (2)"))
        assertTrue(dump.contains("Time and clocks (clocks)"))
        assertTrue(dump.contains("Blood glucose (blood_glucose)"))
        assertTrue(dump.contains("System APIs (2)"))
        assertTrue(dump.contains("Контакты (contacts): on / working"))
        assertTrue(dump.contains("SMS (sms): off / disabled"))
        assertTrue(dump.contains("MCP servers (1)"))
        assertTrue(dump.contains("Singularity"))
        assertTrue(dump.contains("host=https://mcp.example.com"))
        assertTrue(dump.contains("tools=12"))
        assertTrue(dump.contains("--- AppFunctions ---"))
        assertTrue(dump.contains("status=unavailable"))
        assertTrue(dump.contains("com.example.notes"))
        assertTrue(dump.contains("Stored turns: 42"))
        assertTrue(dump.contains("LLM context window: 20"))
        assertTrue(dump.contains("user: Поставь будильник на 16:30"))
        assertFalse(dump.contains("sk-should-redact-please"))
        assertFalse(dump.contains("Bearer "))
        assertTrue(dump.contains("api_key=" ) || dump.contains("api_key***") || dump.contains("***"))
    }
}
