package ru.vox.assistant.ui.memory

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ru.vox.assistant.data.ActionRecipe
import ru.vox.assistant.ui.components.CompactDeleteIconButton
import ru.vox.assistant.ui.components.CompactListRow

@Composable
fun ActionRecipeRow(
    recipe: ActionRecipe,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CompactListRow(
        title = MemoryListFormatting.actionTitle(recipe),
        subtitle = MemoryListFormatting.actionSubtitle(recipe),
        onClick = onOpen,
        rowContentDescription = MemoryListFormatting.actionRowContentDescription(recipe),
        modifier = modifier,
        trailing = {
            CompactDeleteIconButton(
                itemLabel = "сценарий ${MemoryListFormatting.actionTitle(recipe)}",
                onClick = onDelete,
            )
        },
    )
}
