package ru.vox.assistant.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoxNavigationTest {

    @Test
    fun rootTabs_areAssistantTasksNotesAndSettings() {
        assertEquals(
            listOf(
                VoxNavigation.CHAT,
                VoxNavigation.TASKS,
                VoxNavigation.NOTES,
                VoxNavigation.SETTINGS,
            ),
            VoxNavigation.rootTabs,
        )
        assertEquals(4, VoxNavigation.rootTabs.size)
        assertEquals(4, VoxBottomTabs.size)
        assertEquals(
            listOf(
                VoxNavigation.CHAT,
                VoxNavigation.TASKS,
                VoxNavigation.NOTES,
                VoxNavigation.SETTINGS,
            ),
            VoxBottomTabs.map { it.route },
        )
        assertEquals(
            ru.vox.assistant.R.string.nav_assistant,
            VoxBottomTabs.first().labelRes,
        )
        assertEquals(
            ru.vox.assistant.R.string.nav_tasks,
            VoxBottomTabs[1].labelRes,
        )
        assertEquals(
            ru.vox.assistant.R.string.nav_notes,
            VoxBottomTabs[2].labelRes,
        )
        assertFalse(VoxNavigation.rootTabs.contains(VoxNavigation.PLAN))
        assertFalse(VoxNavigation.rootTabs.contains(VoxNavigation.MEMORY))
    }

    @Test
    fun settingsHub_exposesTwelveNestedDestinations() {
        assertEquals(
            listOf(
                VoxNavigation.PERMISSIONS,
                VoxNavigation.SYSTEM_APIS,
                VoxNavigation.APP_FUNCTIONS,
                VoxNavigation.MCP_SERVERS,
                VoxNavigation.DEFAULT_APPS,
                VoxNavigation.APP_EXPLORER,
                VoxNavigation.SELF_CHECK,
                VoxNavigation.LANGUAGE,
                VoxNavigation.MODELS,
                VoxNavigation.LLM,
                VoxNavigation.ON_DEVICE_LLM,
                VoxNavigation.TEST,
            ),
            VoxNavigation.settingsHubDestinations,
        )
        assertEquals(12, VoxNavigation.settingsHubDestinations.size)
    }

    @Test
    fun showsBottomBar_onlyOnRootTabs() {
        assertTrue(VoxNavigation.showsBottomBar(VoxNavigation.CHAT))
        assertTrue(VoxNavigation.showsBottomBar(VoxNavigation.TASKS))
        assertTrue(VoxNavigation.showsBottomBar(VoxNavigation.NOTES))
        assertTrue(VoxNavigation.showsBottomBar(VoxNavigation.SETTINGS))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.PLAN))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.MEMORY))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.voxTaskRoute("1")))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.voxNoteRoute("1")))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.PERMISSIONS))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.SYSTEM_APIS))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.APP_FUNCTIONS))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.MCP_SERVERS))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.DEFAULT_APPS))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.defaultAppPickerRoute("clocks")))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.mcpServerEditRoute("x")))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.MODELS))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.LLM))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.ON_DEVICE_LLM))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.TEST))
        assertFalse(VoxNavigation.showsBottomBar(null))
        assertFalse(VoxNavigation.showsBottomBar("unknown"))
    }

    @Test
    fun floatingBarPolicy_combinesRouteAndIme() {
        assertEquals(
            VoxNavigation.showsBottomBar(VoxNavigation.CHAT),
            VoxBottomBarStyle.shouldShowFloatingBar(VoxNavigation.CHAT, imeVisible = false),
        )
        assertEquals(
            VoxNavigation.showsBottomBar(VoxNavigation.SETTINGS),
            VoxBottomBarStyle.shouldShowFloatingBar(VoxNavigation.SETTINGS, imeVisible = false),
        )
        assertFalse(
            VoxBottomBarStyle.shouldShowFloatingBar(VoxNavigation.CHAT, imeVisible = true),
        )
        assertFalse(
            VoxBottomBarStyle.shouldShowFloatingBar(VoxNavigation.PLAN, imeVisible = false),
        )
        assertFalse(
            VoxBottomBarStyle.shouldShowFloatingBar(VoxNavigation.MEMORY, imeVisible = false),
        )
    }

    @Test
    fun nestedSettingsRoutes_matchHubDestinations() {
        VoxNavigation.settingsHubDestinations.forEach { route ->
            assertTrue(VoxNavigation.isNestedSettingsRoute(route))
            assertFalse(VoxNavigation.isRootTab(route))
        }
        assertTrue(VoxNavigation.isRootTab(VoxNavigation.CHAT))
        assertTrue(VoxNavigation.isRootTab(VoxNavigation.TASKS))
        assertTrue(VoxNavigation.isRootTab(VoxNavigation.NOTES))
        assertTrue(VoxNavigation.isRootTab(VoxNavigation.SETTINGS))
        assertFalse(VoxNavigation.isRootTab(VoxNavigation.PLAN))
        assertFalse(VoxNavigation.isRootTab(VoxNavigation.MEMORY))
    }

    @Test
    fun titleResFor_coversAllDestinations() {
        listOf(
            VoxNavigation.CHAT,
            VoxNavigation.TASKS,
            VoxNavigation.NOTES,
            VoxNavigation.PLAN,
            VoxNavigation.MEMORY,
            VoxNavigation.SETTINGS,
            VoxNavigation.PERMISSIONS,
            VoxNavigation.SYSTEM_APIS,
            VoxNavigation.APP_FUNCTIONS,
            VoxNavigation.MCP_SERVERS,
            VoxNavigation.DEFAULT_APPS,
            VoxNavigation.APP_EXPLORER,
            VoxNavigation.APP_EXPLORER_PICKER,
            VoxNavigation.SELF_CHECK,
            VoxNavigation.LANGUAGE,
            VoxNavigation.MODELS,
            VoxNavigation.LLM,
            VoxNavigation.ON_DEVICE_LLM,
            VoxNavigation.TEST,
            VoxNavigation.PLAN_COMPLETED,
            VoxNavigation.planTaskRoute("abc"),
            VoxNavigation.voxTaskRoute("abc"),
            VoxNavigation.voxNoteRoute("abc"),
            VoxNavigation.memoryFactRoute("abc"),
            VoxNavigation.memoryActionRoute("abc"),
            VoxNavigation.defaultAppPickerRoute("clocks"),
            VoxNavigation.mcpServerEditRoute("abc"),
            VoxNavigation.appExplorerDetailRoute("com.example.app"),
        ).forEach { route ->
            assertTrue(VoxNavigation.titleResFor(route) != null)
        }
        assertEquals(ru.vox.assistant.R.string.nav_assistant, VoxNavigation.titleResFor(VoxNavigation.CHAT))
        assertEquals(ru.vox.assistant.R.string.nav_tasks, VoxNavigation.titleResFor(VoxNavigation.TASKS))
        assertEquals(ru.vox.assistant.R.string.nav_notes, VoxNavigation.titleResFor(VoxNavigation.NOTES))
        assertEquals(null, VoxNavigation.titleResFor("missing"))
    }

    @Test
    fun tasksNestedEditor_hidesBottomBar() {
        assertTrue(VoxNavigation.isNestedTasksRoute(VoxNavigation.voxTaskRoute("new")))
        assertFalse(VoxNavigation.isNestedTasksRoute(VoxNavigation.TASKS))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.voxTaskRoute("1")))
        assertEquals("vox_task/new", VoxNavigation.voxTaskRoute())
    }

    @Test
    fun notesNestedEditor_hidesBottomBar() {
        assertTrue(VoxNavigation.isNestedNotesRoute(VoxNavigation.voxNoteRoute("new")))
        assertFalse(VoxNavigation.isNestedNotesRoute(VoxNavigation.NOTES))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.voxNoteRoute("1")))
        assertEquals("vox_note/new", VoxNavigation.voxNoteRoute())
    }

    @Test
    fun planMemoryNestedRoutes_hideBottomBar() {
        assertTrue(VoxNavigation.isNestedPlanMemoryRoute(VoxNavigation.PLAN))
        assertTrue(VoxNavigation.isNestedPlanMemoryRoute(VoxNavigation.MEMORY))
        assertTrue(VoxNavigation.isNestedPlanMemoryRoute(VoxNavigation.PLAN_COMPLETED))
        assertTrue(VoxNavigation.isNestedPlanMemoryRoute(VoxNavigation.planTaskRoute("new")))
        assertTrue(VoxNavigation.isNestedPlanMemoryRoute(VoxNavigation.memoryFactRoute("id1")))
        assertTrue(VoxNavigation.isNestedPlanMemoryRoute(VoxNavigation.memoryActionRoute("r1")))
        assertFalse(VoxNavigation.isNestedPlanMemoryRoute(VoxNavigation.CHAT))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.PLAN))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.MEMORY))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.PLAN_COMPLETED))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.planTaskRoute("x")))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.memoryFactRoute("y")))
        assertFalse(VoxNavigation.showsBottomBar(VoxNavigation.memoryActionRoute("z")))
    }

    @Test
    fun planTaskAndMemoryFactRoutes_useNewSentinel() {
        assertEquals("plan_task/new", VoxNavigation.planTaskRoute())
        assertEquals("memory_fact/new", VoxNavigation.memoryFactRoute())
        assertEquals("memory_action/abc", VoxNavigation.memoryActionRoute("abc"))
        assertEquals(VoxNavigation.NEW_ITEM_ID, "new")
        assertEquals(6, VoxNavigation.planMemoryNestedDestinations.size)
    }

    @Test
    fun assistantMenu_listsClearMemoryPlanInOrder() {
        assertEquals(
            listOf(
                AssistantMenuAction.CLEAR_CHAT,
                AssistantMenuAction.MEMORY,
                AssistantMenuAction.PLAN,
            ),
            AssistantMenu.actions,
        )
    }

    @Test
    fun appVersionLabel_matchesSettingsFooterFormat() {
        assertEquals("Vox v1.2.3 (42)", AppVersionLabel.display("1.2.3", 42))
        assertEquals("Vox 1.2.3 (42)", AppVersionLabel.contentDescription("1.2.3", 42))
    }
}
