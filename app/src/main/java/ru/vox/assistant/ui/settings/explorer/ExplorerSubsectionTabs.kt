package ru.vox.assistant.ui.settings.explorer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ru.vox.assistant.R
import ru.vox.assistant.ui.components.VoxCompactListStyle

enum class ExplorerSubsection {
    EXPLORATION,
    SCENARIOS,
}

@Composable
fun ExplorerSubsectionTabs(
    selected: ExplorerSubsection,
    onSelect: (ExplorerSubsection) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(scheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ExplorerTabSegment(
            label = stringResource(R.string.settings_app_explorer_tab_exploration),
            selected = selected == ExplorerSubsection.EXPLORATION,
            onClick = { onSelect(ExplorerSubsection.EXPLORATION) },
            modifier = Modifier.weight(1f),
        )
        ExplorerTabSegment(
            label = stringResource(R.string.settings_app_explorer_tab_scenarios),
            selected = selected == ExplorerSubsection.SCENARIOS,
            onClick = { onSelect(ExplorerSubsection.SCENARIOS) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ExplorerTabSegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val bg = if (selected) scheme.primary else scheme.primary.copy(alpha = 0f)
    val fg = if (selected) scheme.onPrimary else scheme.onSurfaceVariant
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        color = fg,
        modifier = modifier
            .heightIn(min = VoxCompactListStyle.MIN_TOUCH_DP.dp)
            .defaultMinSize(minHeight = VoxCompactListStyle.MIN_TOUCH_DP.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(bg)
            .semantics(mergeDescendants = true) {
                role = Role.Tab
                this.selected = selected
                contentDescription = label
            }
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true, color = scheme.primary),
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 12.dp),
        textAlign = TextAlign.Center,
    )
}
