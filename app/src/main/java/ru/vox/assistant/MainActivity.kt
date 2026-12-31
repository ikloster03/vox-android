package ru.vox.assistant

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.vox.assistant.i18n.AppLocaleController
import ru.vox.assistant.ui.chat.ChatScreen
import ru.vox.assistant.ui.memory.ActionRecipeDetailScreen
import ru.vox.assistant.ui.memory.MemoryFactEditorScreen
import ru.vox.assistant.ui.memory.MemoryScreen
import ru.vox.assistant.ui.models.ModelsScreen
import ru.vox.assistant.ui.navigation.SettingsSubScreenScaffold
import ru.vox.assistant.ui.navigation.TelegramBottomBar
import ru.vox.assistant.ui.navigation.VoxBottomBarContentGap
import ru.vox.assistant.ui.navigation.VoxBottomBarStyle
import ru.vox.assistant.ui.navigation.VoxDeepLink
import ru.vox.assistant.ui.navigation.VoxNavigation
import ru.vox.assistant.ui.notes.NotesScreen
import ru.vox.assistant.ui.notes.VoxNoteEditorScreen
import ru.vox.assistant.ui.plan.PlanCompletedScreen
import ru.vox.assistant.ui.plan.PlanScreen
import ru.vox.assistant.ui.plan.PlanTaskEditorScreen
import ru.vox.assistant.ui.settings.AppFunctionsScreen
import ru.vox.assistant.ui.settings.DefaultAppPickerScreen
import ru.vox.assistant.ui.settings.DefaultAppsScreen
import ru.vox.assistant.ui.settings.LanguageSettingsScreen
import ru.vox.assistant.ui.settings.LlmSettingsScreen
import ru.vox.assistant.ui.settings.McpServerEditorScreen
import ru.vox.assistant.ui.settings.McpServersScreen
import ru.vox.assistant.ui.settings.OnDeviceLlmSettingsScreen
import ru.vox.assistant.ui.settings.SettingsHubScreen
import ru.vox.assistant.ui.settings.SystemApisScreen
import ru.vox.assistant.ui.settings.explorer.AppExplorerDetailScreen
import ru.vox.assistant.ui.settings.explorer.AppExplorerListScreen
import ru.vox.assistant.ui.settings.explorer.AppExplorerPickerScreen
import ru.vox.assistant.ui.settings.selfcheck.SelfCheckScreen
import ru.vox.assistant.ui.setup.SetupScreen
import ru.vox.assistant.ui.tasks.TasksScreen
import ru.vox.assistant.ui.tasks.VoxTaskEditorScreen
import ru.vox.assistant.ui.test.CommandTestScreen
import ru.vox.assistant.ui.theme.Appearance
import ru.vox.assistant.ui.theme.VoxTheme

class MainActivity : ComponentActivity() {
    private val _deepLinks = MutableStateFlow<VoxDeepLink?>(null)
    val deepLinks: StateFlow<VoxDeepLink?> = _deepLinks.asStateFlow()

    override fun attachBaseContext(newBase: android.content.Context) {
        val app = newBase.applicationContext
        val wrapped = if (app is VoxApp && app.hasLanguagePreferences()) {
            AppLocaleController.wrapContext(newBase, app.languagePreferences.load())
        } else {
            val prefs = ru.vox.assistant.i18n.LanguagePreferences(newBase)
            AppLocaleController.wrapContext(newBase, prefs.load())
        }
        super.attachBaseContext(wrapped)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consumeDeepLink(intent)
        enableEdgeToEdge()
        setContent {
            val preferences = remember { getSharedPreferences("appearance", MODE_PRIVATE) }
            var appearance by remember {
                mutableStateOf(Appearance.restore(preferences.getString("mode", null)))
            }
            val dark = appearance.isDark(androidx.compose.foundation.isSystemInDarkTheme())
            SideEffect {
                window.insetsController?.setSystemBarsAppearance(
                    if (dark) 0 else LIGHT_BARS,
                    LIGHT_BARS,
                )
            }
            VoxTheme(dark) {
                VoxRoot(
                    startInTest = false,
                    appearance = appearance,
                    onAppearanceChange = {
                        appearance = it
                        preferences.edit().putString("mode", it.name).apply()
                    },
                    deepLinks = deepLinks,
                    onDeepLinkConsumed = { _deepLinks.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeDeepLink(intent)
    }

    private fun consumeDeepLink(intent: Intent?) {
        if (intent == null) return
        val route = intent.getStringExtra(EXTRA_OPEN_ROUTE)?.takeIf { it.isNotBlank() } ?: return
        val banner = intent.getStringExtra(EXTRA_EXPLORER_COMPLETION_BANNER)
        _deepLinks.value = VoxDeepLink(
            route = route,
            explorerCompletionBanner = banner,
        )
        intent.removeExtra(EXTRA_OPEN_ROUTE)
        intent.removeExtra(EXTRA_EXPLORER_COMPLETION_BANNER)
    }

    companion object {
        const val EXTRA_OPEN_ROUTE = "ru.vox.assistant.OPEN_ROUTE"
        const val EXTRA_EXPLORER_COMPLETION_BANNER = "ru.vox.assistant.EXPLORER_COMPLETION_BANNER"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun VoxRoot(
    startInTest: Boolean,
    appearance: Appearance = Appearance.SYSTEM,
    onAppearanceChange: (Appearance) -> Unit = {},
    deepLinks: StateFlow<VoxDeepLink?> = MutableStateFlow(null),
    onDeepLinkConsumed: () -> Unit = {},
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val current = backStack?.destination?.route
    val imeVisible = WindowInsets.isImeVisible
    val showBottomBar = VoxBottomBarStyle.shouldShowFloatingBar(current, imeVisible)
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Pill applies navigationBarsPadding itself; content must reserve the same inset + above-pill gap.
    val bottomContentPad = if (showBottomBar) {
        VoxBottomBarContentGap + navBarBottom
    } else {
        0.dp
    }
    val app = LocalContext.current.applicationContext as VoxApp
    val pendingDeepLink by deepLinks.collectAsState()
    var explorerBanner by remember { mutableStateOf<String?>(null) }

    fun navigateRootTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun navigateFromSettingsHub(route: String) {
        navController.navigate(route)
    }

    fun navigateBackToSettings() {
        val popped = navController.popBackStack(VoxNavigation.SETTINGS, inclusive = false)
        if (!popped) {
            navigateRootTab(VoxNavigation.SETTINGS)
        }
    }

    fun navigateBackToAssistant() {
        val popped = navController.popBackStack(VoxNavigation.CHAT, inclusive = false)
        if (!popped) {
            navigateRootTab(VoxNavigation.CHAT)
        }
    }

    fun navigateFromAssistant(route: String) {
        navController.navigate(route) { launchSingleTop = true }
    }

    fun navigateToExplorerList() {
        navigateRootTab(VoxNavigation.SETTINGS)
        navController.navigate(VoxNavigation.APP_EXPLORER) {
            launchSingleTop = true
        }
    }

    LaunchedEffect(pendingDeepLink?.seq) {
        val link = pendingDeepLink ?: return@LaunchedEffect
        when (link.route) {
            VoxNavigation.APP_EXPLORER -> {
                explorerBanner = link.explorerCompletionBanner
                navigateToExplorerList()
            }
            else -> {
                if (VoxNavigation.isRootTab(link.route)) {
                    navigateRootTab(link.route)
                } else if (VoxNavigation.isNestedSettingsRoute(link.route)) {
                    navigateRootTab(VoxNavigation.SETTINGS)
                    navController.navigate(link.route) { launchSingleTop = true }
                } else if (VoxNavigation.isNestedPlanMemoryRoute(link.route)) {
                    navigateRootTab(VoxNavigation.CHAT)
                    navController.navigate(link.route) { launchSingleTop = true }
                } else if (VoxNavigation.isNestedTasksRoute(link.route)) {
                    navigateRootTab(VoxNavigation.TASKS)
                    navController.navigate(link.route) { launchSingleTop = true }
                } else if (VoxNavigation.isNestedNotesRoute(link.route)) {
                    navigateRootTab(VoxNavigation.NOTES)
                    navController.navigate(link.route) { launchSingleTop = true }
                }
            }
        }
        onDeepLinkConsumed()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            // Status bar only — bottom inset: floating pill (nav bars) or imePadding when IME open.
            contentWindowInsets = WindowInsets.statusBars,
        ) { scaffoldPadding ->
            NavHost(
                navController = navController,
                startDestination = if (startInTest) {
                    VoxNavigation.TEST
                } else {
                    VoxNavigation.CHAT
                },
                modifier = Modifier
                    .padding(scaffoldPadding)
                    // Reserve pill + nav bars + ~12.dp gap while visible; drop when IME opens.
                    .padding(bottom = bottomContentPad)
                    // Lift content above the keyboard; when IME is closed this is a no-op (no double nav inset).
                    .imePadding()
                    .fillMaxSize(),
            ) {
                composable(VoxNavigation.CHAT) {
                    ChatScreen(
                        onOpenMemory = { navigateFromAssistant(VoxNavigation.MEMORY) },
                        onOpenPlan = { navigateFromAssistant(VoxNavigation.PLAN) },
                    )
                }
                composable(VoxNavigation.TASKS) {
                    TasksScreen()
                }
                composable(
                    route = VoxNavigation.VOX_TASK,
                    arguments = listOf(
                        navArgument(VoxNavigation.TASK_ID_ARG) {
                            type = NavType.StringType
                        },
                    ),
                ) { entry ->
                    VoxTaskEditorScreen(
                        taskId = entry.arguments?.getString(VoxNavigation.TASK_ID_ARG),
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(VoxNavigation.NOTES) {
                    NotesScreen()
                }
                composable(
                    route = VoxNavigation.VOX_NOTE,
                    arguments = listOf(
                        navArgument(VoxNavigation.NOTE_ID_ARG) {
                            type = NavType.StringType
                        },
                    ),
                ) { entry ->
                    VoxNoteEditorScreen(
                        noteId = entry.arguments?.getString(VoxNavigation.NOTE_ID_ARG),
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(VoxNavigation.PLAN) {
                    PlanScreen(
                        onBack = ::navigateBackToAssistant,
                        onOpenTask = { taskId ->
                            navController.navigate(VoxNavigation.planTaskRoute(taskId))
                        },
                        onOpenCompleted = {
                            navController.navigate(VoxNavigation.PLAN_COMPLETED)
                        },
                    )
                }
                composable(VoxNavigation.PLAN_COMPLETED) {
                    PlanCompletedScreen(
                        onBack = { navController.popBackStack() },
                        onOpenTask = { taskId ->
                            navController.navigate(VoxNavigation.planTaskRoute(taskId))
                        },
                    )
                }
                composable(
                    route = VoxNavigation.PLAN_TASK,
                    arguments = listOf(
                        navArgument(VoxNavigation.TASK_ID_ARG) {
                            type = NavType.StringType
                        },
                    ),
                ) { entry ->
                    PlanTaskEditorScreen(
                        taskId = entry.arguments?.getString(VoxNavigation.TASK_ID_ARG),
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(VoxNavigation.MEMORY) {
                    MemoryScreen(
                        onBack = ::navigateBackToAssistant,
                        onOpenFact = { factId ->
                            navController.navigate(VoxNavigation.memoryFactRoute(factId))
                        },
                        onOpenAction = { recipeId ->
                            navController.navigate(VoxNavigation.memoryActionRoute(recipeId))
                        },
                    )
                }
                composable(
                    route = VoxNavigation.MEMORY_FACT,
                    arguments = listOf(
                        navArgument(VoxNavigation.FACT_ID_ARG) {
                            type = NavType.StringType
                        },
                    ),
                ) { entry ->
                    MemoryFactEditorScreen(
                        factId = entry.arguments?.getString(VoxNavigation.FACT_ID_ARG),
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(
                    route = VoxNavigation.MEMORY_ACTION,
                    arguments = listOf(
                        navArgument(VoxNavigation.RECIPE_ID_ARG) {
                            type = NavType.StringType
                        },
                    ),
                ) { entry ->
                    ActionRecipeDetailScreen(
                        recipeId = entry.arguments?.getString(VoxNavigation.RECIPE_ID_ARG),
                        onBack = { navController.popBackStack() },
                    )
                }
                composable(VoxNavigation.SETTINGS) {
                    SettingsHubScreen(::navigateFromSettingsHub, appearance, onAppearanceChange)
                }
                composable(VoxNavigation.PERMISSIONS) {
                    SettingsSubScreenScaffold(
                        title = stringResource(R.string.settings_permissions),
                        onBack = ::navigateBackToSettings,
                    ) { padding ->
                        SetupScreen(modifier = Modifier.padding(padding))
                    }
                }
                composable(VoxNavigation.SYSTEM_APIS) {
                    SettingsSubScreenScaffold(
                        title = stringResource(R.string.settings_system_apis),
                        onBack = ::navigateBackToSettings,
                    ) { padding ->
                        SystemApisScreen(
                            onOpenAppFunctions = {
                                navController.navigate(VoxNavigation.APP_FUNCTIONS)
                            },
                            modifier = Modifier.padding(padding),
                        )
                    }
                }
                composable(VoxNavigation.APP_FUNCTIONS) {
                    SettingsSubScreenScaffold(
                        title = stringResource(R.string.settings_app_functions),
                        onBack = ::navigateBackToSettings,
                    ) { padding ->
                        AppFunctionsScreen(modifier = Modifier.padding(padding))
                    }
                }
                composable(VoxNavigation.MCP_SERVERS) {
                    SettingsSubScreenScaffold(
                        title = stringResource(R.string.settings_mcp),
                        onBack = ::navigateBackToSettings,
                    ) { padding ->
                        McpServersScreen(
                            onOpenServer = { id ->
                                navController.navigate(VoxNavigation.mcpServerEditRoute(id))
                            },
                            modifier = Modifier.padding(padding),
                        )
                    }
                }
                composable(
                    route = VoxNavigation.MCP_SERVER_EDIT,
                    arguments = listOf(
                        navArgument(VoxNavigation.SERVER_ID_ARG) { type = NavType.StringType },
                    ),
                ) { entry ->
                    SettingsSubScreenScaffold(
                        title = stringResource(R.string.settings_mcp_edit),
                        onBack = { navController.popBackStack() },
                    ) { padding ->
                        McpServerEditorScreen(
                            serverId = entry.arguments?.getString(VoxNavigation.SERVER_ID_ARG),
                            onDone = { navController.popBackStack() },
                            modifier = Modifier.padding(padding),
                        )
                    }
                }
                composable(VoxNavigation.DEFAULT_APPS) {
                    SettingsSubScreenScaffold(
                        title = stringResource(R.string.settings_default_apps),
                        onBack = ::navigateBackToSettings,
                    ) { padding ->
                        DefaultAppsScreen(
                            onOpenCategory = { route -> navController.navigate(route) },
                            modifier = Modifier.padding(padding),
                        )
                    }
                }
                composable(VoxNavigation.APP_EXPLORER) {
                    SettingsSubScreenScaffold(
                        title = stringResource(R.string.settings_app_explorer),
                        onBack = ::navigateBackToSettings,
                    ) { padding ->
                        AppExplorerListScreen(
                            onOpenDetail = { pkg ->
                                navController.navigate(VoxNavigation.appExplorerDetailRoute(pkg))
                            },
                            onOpenPicker = {
                                navController.navigate(VoxNavigation.APP_EXPLORER_PICKER)
                            },
                            completionBanner = explorerBanner,
                            onCompletionBannerShown = {
                                app.appExplorerSession.clearCompletionBanner()
                                app.appExplorerBatchSession.clearCompletionBanner()
                            },
                            modifier = Modifier.padding(padding),
                        )
                    }
                }
                composable(
                    route = VoxNavigation.APP_EXPLORER_DETAIL,
                    arguments = listOf(
                        navArgument(VoxNavigation.PACKAGE_NAME_ARG) {
                            type = NavType.StringType
                        },
                    ),
                ) { entry ->
                    val pkg = entry.arguments
                        ?.getString(VoxNavigation.PACKAGE_NAME_ARG)
                        .orEmpty()
                    SettingsSubScreenScaffold(
                        title = stringResource(R.string.settings_app_explorer_detail),
                        onBack = { navController.popBackStack() },
                    ) { padding ->
                        AppExplorerDetailScreen(
                            packageName = pkg,
                            onDeleted = { navController.popBackStack() },
                            modifier = Modifier.padding(padding),
                        )
                    }
                }
                composable(VoxNavigation.APP_EXPLORER_PICKER) {
                    SettingsSubScreenScaffold(
                        title = stringResource(R.string.settings_app_explorer_picker),
                        onBack = { navController.popBackStack() },
                    ) { padding ->
                        AppExplorerPickerScreen(
                            onStarted = { navController.popBackStack() },
                            modifier = Modifier.padding(padding),
                        )
                    }
                }
                composable(VoxNavigation.SELF_CHECK) {
                    SettingsSubScreenScaffold(
                        title = stringResource(R.string.settings_self_check),
                        onBack = ::navigateBackToSettings,
                    ) { padding ->
                        SelfCheckScreen(
                            modifier = Modifier.padding(padding),
                            onOpenDefaultApps = {
                                navController.navigate(VoxNavigation.DEFAULT_APPS)
                            },
                        )
                    }
                }
                composable(VoxNavigation.LANGUAGE) {
                    SettingsSubScreenScaffold(
                        title = stringResource(R.string.settings_language),
                        onBack = ::navigateBackToSettings,
                    ) { padding ->
                        LanguageSettingsScreen(modifier = Modifier.padding(padding))
                    }
                }
                composable(
                    route = VoxNavigation.DEFAULT_APP_PICKER,
                    arguments = listOf(
                        navArgument(VoxNavigation.CATEGORY_ID_ARG) {
                            type = NavType.StringType
                        },
                    ),
                ) { entry ->
                    val categoryId = entry.arguments
                        ?.getString(VoxNavigation.CATEGORY_ID_ARG)
                        .orEmpty()
                    SettingsSubScreenScaffold(
                        title = stringResource(R.string.settings_default_apps_picker),
                        onBack = { navController.popBackStack() },
                    ) { padding ->
                        DefaultAppPickerScreen(
                            categoryId = categoryId,
                            onDone = { navController.popBackStack() },
                            modifier = Modifier.padding(padding),
                        )
                    }
                }
                composable(VoxNavigation.MODELS) {
                    SettingsSubScreenScaffold(
                        title = stringResource(R.string.nav_models),
                        onBack = ::navigateBackToSettings,
                    ) { padding ->
                        ModelsScreen(modifier = Modifier.padding(padding))
                    }
                }
                composable(VoxNavigation.LLM) {
                    SettingsSubScreenScaffold(
                        title = stringResource(R.string.nav_llm),
                        onBack = ::navigateBackToSettings,
                    ) { padding ->
                        LlmSettingsScreen(modifier = Modifier.padding(padding))
                    }
                }
                composable(VoxNavigation.ON_DEVICE_LLM) {
                    SettingsSubScreenScaffold(
                        title = stringResource(R.string.settings_on_device_llm),
                        onBack = ::navigateBackToSettings,
                    ) { padding ->
                        OnDeviceLlmSettingsScreen(modifier = Modifier.padding(padding))
                    }
                }
                composable(VoxNavigation.TEST) {
                    SettingsSubScreenScaffold(
                        title = stringResource(R.string.nav_test),
                        onBack = ::navigateBackToSettings,
                    ) { padding ->
                        CommandTestScreen(modifier = Modifier.padding(padding))
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showBottomBar,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            TelegramBottomBar(
                currentRoute = current,
                onTabSelected = ::navigateRootTab,
            )
        }
    }
}

private const val LIGHT_BARS = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
    android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
