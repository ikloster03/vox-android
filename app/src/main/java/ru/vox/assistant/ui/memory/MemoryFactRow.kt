package ru.vox.assistant.ui.memory

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import ru.vox.assistant.R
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
    val context = LocalContext.current
    val strings: (Int) -> String = { id -> context.getString(id) }
    CompactListRow(
        title = MemoryListFormatting.title(fact),
        subtitle = MemoryListFormatting.subtitle(fact, strings),
        onClick = onOpen,
        rowContentDescription = MemoryListFormatting.rowContentDescription(fact, strings),
        modifier = modifier,
        trailing = {
            CompactDeleteIconButton(
                itemLabel = fact.text,
                onClick = onDelete,
                contentDescriptionPrefix = stringResource(R.string.chat_memory_delete),
            )
        },
    )
}
