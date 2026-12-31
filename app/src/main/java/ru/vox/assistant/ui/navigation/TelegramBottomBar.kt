package ru.vox.assistant.ui.navigation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vox.assistant.R

/** Approximate height reserved under root content so the floating pill does not cover UI. */
val VoxBottomBarContentGap = VoxBottomBarStyle.CONTENT_GAP_DP.dp

private val PillShape = RoundedCornerShape(percent = 50)
private val TabShape = RoundedCornerShape(percent = 50)

data class BottomTab(val route: String, val labelRes: Int, val icon: ImageVector)

/** Root pill tabs — Assistant · Tasks · Notes · Settings. */
val VoxBottomTabs: List<BottomTab> = listOf(
    BottomTab(VoxNavigation.CHAT, R.string.nav_assistant, Icons.Rounded.SmartToy),
    BottomTab(VoxNavigation.TASKS, R.string.nav_tasks, Icons.Rounded.Checklist),
    BottomTab(VoxNavigation.NOTES, R.string.nav_notes, Icons.AutoMirrored.Rounded.Notes),
    BottomTab(VoxNavigation.SETTINGS, R.string.nav_settings, Icons.Rounded.Settings),
)

@Composable
fun TelegramBottomBar(
    currentRoute: String?,
    onTabSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val pillColor = scheme.surfaceContainerHigh.copy(alpha = 0.9f)
    val index = VoxBottomTabs.indexOfFirst { it.route == currentRoute }
    val position by animateFloatAsState(index.coerceAtLeast(0).toFloat(), label = "Tab position")
    val glass = Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.09f), Color.Transparent))
    val borderColor = scheme.outlineVariant.copy(alpha = VoxBottomBarStyle.BORDER_ALPHA)
    val bottomBarA11y = stringResource(R.string.nav_bottom_bar_a11y)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = VoxBottomBarStyle.HORIZONTAL_PADDING_DP.dp)
            .padding(bottom = VoxBottomBarStyle.OUTER_BOTTOM_PADDING_DP.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = PillShape,
            color = pillColor,
            shadowElevation = 8.dp,
            tonalElevation = 0.dp,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = bottomBarA11y
                },
        ) {
            Row(
                // Height includes inner padding so the capsule stays ~58–62.dp tall.
                modifier = Modifier
                    .height(VoxBottomBarStyle.HEIGHT_DP.dp)
                    .background(glass)
                    .padding(VoxBottomBarStyle.INNER_PADDING_DP.dp)
                    .drawBehind {
                        if (index < 0) return@drawBehind
                        val width = size.width / VoxBottomTabs.size
                        val slot = if (layoutDirection == LayoutDirection.Rtl) {
                            VoxBottomTabs.lastIndex - position
                        } else {
                            position
                        }
                        drawRoundRect(
                            color = scheme.primary.copy(
                                alpha = VoxBottomBarStyle.SELECTED_SCRIM_ALPHA,
                            ),
                            topLeft = Offset(slot * width, 0f),
                            size = Size(width, size.height),
                            cornerRadius = CornerRadius(size.height / 2),
                        )
                    },
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VoxBottomTabs.forEach { tab ->
                    val selected = currentRoute == tab.route
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        BottomTabItem(
                            tab = tab,
                            selected = selected,
                            onClick = { onTabSelected(tab.route) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomTabItem(
    tab: BottomTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val label = stringResource(tab.labelRes)
    val contentColor = if (selected) scheme.primary else scheme.onSurfaceVariant
    val interaction = remember { MutableInteractionSource() }

    Column(
        modifier = modifier
            .heightIn(min = VoxBottomBarStyle.MIN_TOUCH_TARGET_DP.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Tab
                this.selected = selected
                contentDescription = label
            }
            // Keep the ripple inside the tab.
            .clip(TabShape)
            .fillMaxWidth()
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true, color = scheme.primary),
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(
                horizontal = 2.dp,
                vertical = VoxBottomBarStyle.INNER_PADDING_DP.dp,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = tab.icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(VoxBottomBarStyle.ICON_SIZE_DP.dp),
        )
        Spacer(modifier = Modifier.height(VoxBottomBarStyle.ICON_LABEL_GAP_DP.dp))
        Text(
            text = label,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = VoxBottomBarStyle.LABEL_SP.sp,
            ),
        )
    }
}
