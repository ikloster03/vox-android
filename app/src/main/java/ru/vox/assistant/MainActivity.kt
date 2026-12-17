package ru.vox.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import ru.vox.assistant.ui.chat.ChatScreen
import ru.vox.assistant.ui.models.ModelsScreen
import ru.vox.assistant.ui.settings.LlmSettingsScreen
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

private enum class VoxDest(val route: String, val labelRes: Int) {
    Chat("chat", R.string.nav_chat),
    Setup("setup", R.string.nav_setup),
    Llm("llm", R.string.nav_llm),
    Models("models", R.string.nav_models),
    Test("test", R.string.nav_test),
}

@Composable
private fun VoxRoot(startInTest: Boolean) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val current = backStack?.destination?.route

    Scaffold(
        bottomBar = {
            NavigationBar {
                VoxDest.entries.forEach { dest ->
                    val label = stringResource(dest.labelRes)
                    NavigationBarItem(
                        selected = current == dest.route,
                        onClick = {
                            navController.navigate(dest.route) {
                                popUpTo(VoxDest.Chat.route) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Text(
                                text = label.take(1),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                        label = {
                            Text(
                                text = label,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Clip,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            )
                        },
                        modifier = Modifier.semantics {
                            contentDescription = "Раздел $label"
                        },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = if (startInTest) VoxDest.Test.route else VoxDest.Chat.route,
            modifier = Modifier.padding(padding),
        ) {
            composable(VoxDest.Chat.route) { ChatScreen() }
            composable(VoxDest.Setup.route) { SetupScreen() }
            composable(VoxDest.Llm.route) { LlmSettingsScreen() }
            composable(VoxDest.Models.route) { ModelsScreen() }
            composable(VoxDest.Test.route) { CommandTestScreen() }
        }
    }
}
