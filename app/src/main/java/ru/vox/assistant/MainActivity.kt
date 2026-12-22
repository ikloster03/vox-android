package ru.vox.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import ru.vox.assistant.ui.chat.ChatScreen
import ru.vox.assistant.ui.models.ModelsScreen
import ru.vox.assistant.ui.navigation.SettingsSubScreenScaffold
import ru.vox.assistant.ui.navigation.TelegramBottomBar
import ru.vox.assistant.ui.navigation.VoxBottomBarContentGap
import ru.vox.assistant.ui.navigation.VoxNavigation
import ru.vox.assistant.ui.plan.PlanScreen
import ru.vox.assistant.ui.settings.LlmSettingsScreen
import ru.vox.assistant.ui.settings.SettingsHubScreen
import ru.vox.assistant.ui.setup.SetupScreen
import ru.vox.assistant.ui.test.CommandTestScreen
import ru.vox.assistant.ui.theme.VoxTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VoxTheme {
                VoxRoot(startInTest = false)
            }
        }
    }
}

@Composable
internal fun VoxRoot(startInTest: Boolean) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val current = backStack?.destination?.route
    val showBottomBar = VoxNavigation.showsBottomBar(current)
    val app = LocalContext.current.applicationContext as VoxApp
    val planRepo = remember { app.planRepository }
    val planTasks by planRepo.tasks.collectAsState()
    val planBadge = planTasks.count {
        it.status == ru.vox.assistant.data.PlanTaskStatus.PAUSED ||
            it.status == ru.vox.assistant.data.PlanTaskStatus.IN_PROGRESS
    }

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

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            // Status bar only — bottom inset comes from the floating pill / nested TopAppBar.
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
                    .padding(bottom = if (showBottomBar) VoxBottomBarContentGap else 0.dp)
                    .fillMaxSize(),
            ) {
                composable(VoxNavigation.CHAT) {
                    ChatScreen()
                }
                composable(VoxNavigation.PLAN) {
                    PlanScreen()
                }
                composable(VoxNavigation.SETTINGS) {
                    SettingsHubScreen(onOpenDestination = ::navigateFromSettingsHub)
                }
                composable(VoxNavigation.PERMISSIONS) {
                    SettingsSubScreenScaffold(
                        title = stringResource(R.string.settings_permissions),
                        onBack = ::navigateBackToSettings,
                    ) { padding ->
                        SetupScreen(modifier = Modifier.padding(padding))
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

        if (showBottomBar) {
            TelegramBottomBar(
                currentRoute = current,
                onTabSelected = ::navigateRootTab,
                planBadgeCount = planBadge,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}
