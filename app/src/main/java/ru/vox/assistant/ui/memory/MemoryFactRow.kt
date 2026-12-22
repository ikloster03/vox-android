package ru.vox.assistant.ui.memory

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ru.vox.assistant.data.MemoryFact
import ru.vox.assistant.ui.components.CompactDeleteIconButton
import ru.vox.assistant.ui.components.CompactListRow

@Composable
fun MemoryFactRow(
    fact: MemoryFact,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CompactListRow(
        title = MemoryListFormatting.title(fact),
        subtitle = MemoryListFormatting.subtitle(fact),
        onClick = onOpen,
        rowContentDescription = MemoryListFormatting.rowContentDescription(fact),
        modifier = modifier,
        trailing = {
            CompactDeleteIconButton(
                itemLabel = "факт ${fact.text}",
                onClick = onDelete,
            )
        },
    )
}
