package ru.vox.assistant.ui.tasks

import android.content.Intent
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
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ru.vox.assistant.R
import ru.vox.assistant.ui.common.StorageLoadStatusBanner
import ru.vox.assistant.ui.components.VoxAbovePillFab
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.assistant.ui.components.VoxQuickAddChip
import ru.vox.assistant.ui.components.VoxQuickAddLogic
import ru.vox.assistant.ui.components.VoxQuickAddSheet
import ru.vox.core.data.tasks.TaskProject
import ru.vox.core.data.tasks.TaskShareFormatter

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TasksScreen() {
    val model = tasksRoute()
    val state by model.state.collectAsStateWithLifecycle()
    val dispatch = model::dispatch
    val context = LocalContext.current
    val selection = state.selection
    val projects = state.projects
    val view = selection.view
    val showCompleted = selection.showCompleted
    val quickAdd = selection.quick ?: VoxQuickAddLogic.TaskQuickAddDraft()
    val newProjectName = selection.projectName.orEmpty()
    val visible = state.visible
    var menuOpen by remember { mutableStateOf(false) }
    var showProjectPicker by remember { mutableStateOf(false) }
    fun change(draft: VoxQuickAddLogic.TaskQuickAddDraft?) = dispatch(TasksAction.Quick(draft))
    val headerTitle = TasksViewFiltering.title(view) { context.getString(it) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(text = headerTitle) },
                actions = {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.semantics {
                            contentDescription = context.getString(R.string.tasks_overflow_a11y)
                        },
                    ) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = null)
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (showCompleted) {
                                        stringResource(R.string.tasks_hide_completed_a11y)
                                    } else {
                                        stringResource(R.string.tasks_show_completed_a11y)
                                    },
                                )
                            },
                            onClick = {
                                dispatch(TasksAction.ToggleCompleted)
                                menuOpen = false
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (showCompleted) {
                                        Icons.Rounded.VisibilityOff
                                    } else {
                                        Icons.Rounded.Visibility
                                    },
                                    contentDescription = null,
                                )
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.tasks_share_list_a11y)) },
                            onClick = {
                                menuOpen = false
                                val text = TaskShareFormatter.formatList(
                                    visible,
                                    heading = headerTitle,
                                )
                                shareText(context, text)
                            },
                        )
                        if (view is TasksViewFilter.Project) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.tasks_remove_project)) },
                                onClick = {
                                    menuOpen = false
                                    dispatch(TasksAction.RequestRemoval(view.project))
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.tasks_filter_all)) },
                            onClick = {
                                dispatch(TasksAction.Filter(TasksViewFilter.All))
                                menuOpen = false
                            },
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
                onClick = {
                    val project = (view as? TasksViewFilter.Project)?.project
                    change(
                        VoxQuickAddLogic.TaskQuickAddDraft(
                            projectId = project?.id,
                            projectLabel = project?.name.orEmpty(),
                        ),
                    )
                },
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
                StorageLoadStatusBanner(
                    state = state.loadState,
                    onRetry = { dispatch(TasksAction.Retry) },
                )
                TasksViewChipsRow(
                    projects = projects,
                    selected = view,
                    onSelect = { dispatch(TasksAction.Filter(it)) },
                    onAddProject = { dispatch(TasksAction.ProjectName("")) },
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
                                onOpen = { dispatch(TasksAction.Detail(task.id)) },
                                onToggleComplete = {
                                    dispatch(TasksAction.Complete(task))
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    ProjectRemovalDialog(selection.removal, dispatch)

    // Prefer in-tab detail sheet over navigating away.
    selection.detailId?.let { id ->
        VoxTaskDetailSheet(id) { dispatch(TasksAction.Detail(null)) }
    }

    VoxQuickAddSheet(
        visible = selection.quick != null && !selection.saving,
        onDismiss = { change(null) },
        primaryText = quickAdd.title,
        onPrimaryTextChange = { change(quickAdd.copy(title = it)) },
        placeholder = stringResource(R.string.tasks_quick_add_placeholder),
        primaryFieldContentDescription = stringResource(R.string.tasks_field_title),
        onSubmit = { dispatch(TasksAction.Submit) },
        submitContentDescription = stringResource(R.string.tasks_quick_add_submit_a11y),
        chips = listOf(
            VoxQuickAddChip(
                id = VoxQuickAddLogic.CHIP_DESCRIPTION,
                label = stringResource(R.string.tasks_quick_add_description_chip),
                contentDescription = stringResource(R.string.tasks_quick_add_description_a11y),
                selected = quickAdd.showDescription,
                onClick = {
                    change(quickAdd.copy(showDescription = !quickAdd.showDescription))
                },
            ),
            VoxQuickAddChip(
                id = VoxQuickAddLogic.CHIP_PROJECT,
                label = quickAdd.projectLabel.ifBlank {
                    stringResource(R.string.tasks_view_inbox)
                },
                contentDescription = stringResource(R.string.tasks_quick_add_project_a11y),
                selected = quickAdd.projectId != null,
                onClick = { showProjectPicker = true },
            ),
            VoxQuickAddChip(
                id = VoxQuickAddLogic.CHIP_DATE,
                label = stringResource(R.string.tasks_quick_add_date_chip),
                contentDescription = stringResource(R.string.tasks_quick_add_date_a11y),
                selected = quickAdd.showDates,
                onClick = { change(quickAdd.copy(showDates = !quickAdd.showDates)) },
            ),
        ),
        secondaryContent = {
            if (quickAdd.showDescription) {
                OutlinedTextField(
                    value = quickAdd.description,
                    onValueChange = { change(quickAdd.copy(description = it)) },
                    label = { Text(stringResource(R.string.tasks_field_description)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = context.getString(R.string.tasks_field_description)
                        },
                )
            }
            if (quickAdd.showDates) {
                OutlinedTextField(
                    value = quickAdd.startText,
                    onValueChange = { change(quickAdd.copy(startText = it)) },
                    label = { Text(stringResource(R.string.tasks_field_start)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = quickAdd.endText,
                    onValueChange = { change(quickAdd.copy(endText = it)) },
                    label = { Text(stringResource(R.string.tasks_field_end)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = quickAdd.deadlineText,
                    onValueChange = { change(quickAdd.copy(deadlineText = it)) },
                    label = { Text(stringResource(R.string.tasks_field_deadline)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    )

    if (showProjectPicker) {
        AlertDialog(
            onDismissRequest = { showProjectPicker = false },
            title = { Text(stringResource(R.string.tasks_field_project)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = {
                            change(quickAdd.copy(projectId = null, projectLabel = ""))
                            showProjectPicker = false
                        },
                    ) {
                        Text(stringResource(R.string.tasks_view_inbox))
                    }
                    projects.forEach { project ->
                        TextButton(
                            onClick = {
                                change(
                                    quickAdd.copy(
                                        projectId = project.id,
                                        projectLabel = project.name,
                                    ),
                                )
                                showProjectPicker = false
                            },
                        ) {
                            Text(project.name)
                        }
                    }
                    TextButton(
                        onClick = {
                            showProjectPicker = false
                            dispatch(TasksAction.ProjectName(""))
                        },
                    ) {
                        Text(stringResource(R.string.tasks_project_add_title))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showProjectPicker = false }) {
                    Text(stringResource(R.string.tasks_cancel))
                }
            },
        )
    }

    if (selection.projectName != null) {
        AlertDialog(
            onDismissRequest = { dispatch(TasksAction.ProjectName(null)) },
            title = { Text(stringResource(R.string.tasks_project_add_title)) },
            text = {
                OutlinedTextField(
                    value = newProjectName,
                    onValueChange = { dispatch(TasksAction.ProjectName(it)) },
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
                        dispatch(TasksAction.CreateProject)
                    },
                ) {
                    Text(stringResource(R.string.tasks_save))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        dispatch(TasksAction.ProjectName(null))
                    },
                ) {
                    Text(stringResource(R.string.tasks_cancel))
                }
            },
        )
    }
}

@Composable
private fun ProjectRemovalDialog(pending: TaskProject?, dispatch: (TasksAction) -> Unit) {
    pending?.let { project ->
        AlertDialog(
            onDismissRequest = { dispatch(TasksAction.RequestRemoval(null)) },
            title = { Text(stringResource(R.string.tasks_remove_project)) },
            text = { Text(stringResource(R.string.tasks_remove_body, project.name)) },
            confirmButton = {
                TextButton(onClick = { dispatch(TasksAction.RemoveProject(project)) }) {
                    Text(stringResource(R.string.tasks_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { dispatch(TasksAction.RequestRemoval(null)) }) {
                    Text(stringResource(R.string.tasks_cancel))
                }
            },
        )
    }
}

@Composable
private fun TasksViewChipsRow(
    projects: List<TaskProject>,
    selected: TasksViewFilter,
    onSelect: (TasksViewFilter) -> Unit,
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
        ViewChip(
            selected = selected is TasksViewFilter.Inbox,
            label = stringResource(R.string.tasks_view_inbox),
            a11y = stringResource(R.string.tasks_view_inbox_a11y),
            onClick = { onSelect(TasksViewFilter.Inbox) },
        )
        ViewChip(
            selected = selected is TasksViewFilter.Today,
            label = stringResource(R.string.tasks_view_today),
            a11y = stringResource(R.string.tasks_view_today_a11y),
            onClick = { onSelect(TasksViewFilter.Today) },
        )
        ViewChip(
            selected = selected is TasksViewFilter.Upcoming,
            label = stringResource(R.string.tasks_view_upcoming),
            a11y = stringResource(R.string.tasks_view_upcoming_a11y),
            onClick = { onSelect(TasksViewFilter.Upcoming) },
        )
        projects.forEach { project ->
            ViewChip(
                selected = (selected as? TasksViewFilter.Project)?.project?.id == project.id,
                label = project.name,
                a11y = project.name,
                onClick = { onSelect(TasksViewFilter.Project(project)) },
            )
        }
        val addProjectA11y = stringResource(R.string.tasks_project_add_a11y)
        FilterChip(
            selected = false,
            onClick = onAddProject,
            label = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Add, contentDescription = null)
                    Text(stringResource(R.string.tasks_project_add_chip))
                }
            },
            modifier = Modifier.semantics { contentDescription = addProjectA11y },
        )
    }
}

@Composable
private fun ViewChip(selected: Boolean, label: String, a11y: String, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        modifier = Modifier.semantics { contentDescription = a11y },
    )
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
