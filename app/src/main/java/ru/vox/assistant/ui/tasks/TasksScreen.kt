package ru.vox.assistant.ui.tasks

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.ui.components.VoxAbovePillFab
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.core.data.tasks.TaskListFilter
import ru.vox.core.data.tasks.TaskProject
import ru.vox.core.data.tasks.VoxTask

private sealed class ProjectFilter {
    data object All : ProjectFilter()
    data object Unassigned : ProjectFilter()
    data class Project(val project: TaskProject) : ProjectFilter()
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen(
    onOpenTask: (taskId: String) -> Unit,
    onCreateTask: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val store = remember { app.voxTasksStore }
    val allTasks by store.tasks.collectAsState()
    val projects by store.projects.collectAsState()

    var filter by remember { mutableStateOf<ProjectFilter>(ProjectFilter.All) }
    var showCompleted by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<VoxTask?>(null) }
    var showAddProject by remember { mutableStateOf(false) }
    var newProjectName by remember { mutableStateOf("") }

    val listFilter = when (val f = filter) {
        ProjectFilter.All -> TaskListFilter(includeCompleted = showCompleted)
        ProjectFilter.Unassigned -> TaskListFilter(
            unassignedOnly = true,
            includeCompleted = showCompleted,
        )
        is ProjectFilter.Project -> TaskListFilter(
            projectId = f.project.id,
            includeCompleted = showCompleted,
        )
    }
    val visible = remember(allTasks, filter, showCompleted) {
        store.listTasks(listFilter)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(text = stringResource(R.string.nav_tasks))
                },
                actions = {
                    val completedToggleA11y = if (showCompleted) {
                        stringResource(R.string.tasks_hide_completed_a11y)
                    } else {
                        stringResource(R.string.tasks_show_completed_a11y)
                    }
                    IconButton(
                        onClick = { showCompleted = !showCompleted },
                        modifier = Modifier.semantics {
                            contentDescription = completedToggleA11y
                        },
                    ) {
                        Icon(
                            imageVector = if (showCompleted) {
                                Icons.Rounded.VisibilityOff
                            } else {
                                Icons.Rounded.Visibility
                            },
                            contentDescription = null,
                        )
                    }
                    val shareListA11y = stringResource(R.string.tasks_share_list_a11y)
                    IconButton(
                        onClick = {
                            val text = store.formatTasksShareText(
                                visible,
                                heading = context.getString(R.string.nav_tasks),
                            )
                            shareText(context, text)
                        },
                        modifier = Modifier.semantics {
                            contentDescription = shareListA11y
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
        floatingActionButton = {
            VoxAbovePillFab(
                onClick = onCreateTask,
                contentDescription = stringResource(R.string.tasks_add_fab_a11y),
            )
        },
    ) { scaffoldPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(scaffoldPadding)
                .navigationBarsPadding(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                ProjectChipsRow(
                    projects = projects,
                    selected = filter,
                    onSelect = { filter = it },
                    onAddProject = { showAddProject = true },
                )
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = VoxCompactListStyle.SCREEN_HORIZONTAL_DP.dp,
                        end = VoxCompactListStyle.SCREEN_HORIZONTAL_DP.dp,
                        top = 8.dp,
                        bottom = VoxCompactListStyle.LIST_FAB_CLEARANCE_DP.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(
                        VoxCompactListStyle.ROW_SPACING_DP.dp,
                    ),
                ) {
                    if (visible.isEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.tasks_empty),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.semantics {
                                    contentDescription = context.getString(R.string.tasks_empty)
                                },
                            )
                        }
                    } else {
                        items(visible, key = { it.id }) { task ->
                            VoxTaskRow(
                                task = task,
                                onOpen = { onOpenTask(task.id.toString()) },
                                onToggleComplete = {
                                    store.setCompleted(task.id, !task.isCompleted)
                                    val msg = if (!task.isCompleted) {
                                        context.getString(
                                            R.string.tasks_announced_completed,
                                            task.title,
                                        )
                                    } else {
                                        context.getString(
                                            R.string.tasks_announced_active,
                                            task.title,
                                        )
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                },
                                onShare = {
                                    shareText(context, store.formatTaskShareText(task))
                                },
                                onDelete = { pendingDelete = task },
                            )
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { task ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.tasks_delete_confirm_title)) },
            text = {
                Text(stringResource(R.string.tasks_delete_confirm_body, task.title))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        store.deleteTask(task.id)
                        Toast.makeText(
                            context,
                            context.getString(R.string.tasks_announced_deleted, task.title),
                            Toast.LENGTH_SHORT,
                        ).show()
                        pendingDelete = null
                    },
                ) {
                    Text(stringResource(R.string.tasks_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.tasks_cancel))
                }
            },
        )
    }

    if (showAddProject) {
        AlertDialog(
            onDismissRequest = { showAddProject = false },
            title = { Text(stringResource(R.string.tasks_project_add_title)) },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = newProjectName,
                    onValueChange = { newProjectName = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.tasks_field_project)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = context.getString(R.string.tasks_field_project)
                        },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val name = newProjectName.trim()
                        if (name.isNotEmpty()) {
                            store.createProject(name)
                            Toast.makeText(
                                context,
                                context.getString(R.string.tasks_announced_project_created, name),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                        newProjectName = ""
                        showAddProject = false
                    },
                ) {
                    Text(stringResource(R.string.tasks_save))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        newProjectName = ""
                        showAddProject = false
                    },
                ) {
                    Text(stringResource(R.string.tasks_cancel))
                }
            },
        )
    }
}

@Composable
private fun ProjectChipsRow(
    projects: List<TaskProject>,
    selected: ProjectFilter,
    onSelect: (ProjectFilter) -> Unit,
    onAddProject: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = VoxCompactListStyle.SCREEN_HORIZONTAL_DP.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val allA11y = stringResource(R.string.tasks_filter_all_a11y)
        FilterChip(
            selected = selected is ProjectFilter.All,
            onClick = { onSelect(ProjectFilter.All) },
            label = { Text(stringResource(R.string.tasks_filter_all)) },
            modifier = Modifier.semantics { contentDescription = allA11y },
        )
        projects.forEach { project ->
            FilterChip(
                selected = (selected as? ProjectFilter.Project)?.project?.id == project.id,
                onClick = { onSelect(ProjectFilter.Project(project)) },
                label = { Text(project.name) },
                modifier = Modifier.semantics { contentDescription = project.name },
            )
        }
        val addProjectA11y = stringResource(R.string.tasks_project_add_a11y)
        FilterChip(
            selected = false,
            onClick = onAddProject,
            label = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                    )
                    Text(stringResource(R.string.tasks_project_add_chip))
                }
            },
            modifier = Modifier.semantics { contentDescription = addProjectA11y },
        )
    }
}

private fun shareText(context: android.content.Context, text: String) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.nav_tasks))
    }
    context.startActivity(
        Intent.createChooser(intent, context.getString(R.string.tasks_share)),
    )
}
