package ru.vox.assistant.ui.navigation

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.vox.assistant.R

/** Approximate height reserved under root content so the floating pill does not cover UI. */
val VoxBottomBarContentGap = VoxBottomBarStyle.CONTENT_GAP_DP.dp

private val PillShape = RoundedCornerShape(percent = 50)
private val TabShape = RoundedCornerShape(percent = 50)
private val BadgeBackground = Color(0xFFE53935)

data class BottomTab(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
)

val VoxBottomTabs: List<BottomTab> = listOf(
    BottomTab(VoxNavigation.CHAT, R.string.nav_chat, Icons.Rounded.ChatBubble),
    BottomTab(VoxNavigation.PLAN, R.string.nav_plan, Icons.AutoMirrored.Rounded.EventNote),
    BottomTab(VoxNavigation.MEMORY, R.string.nav_memory, Icons.Rounded.Memory),
    BottomTab(VoxNavigation.SETTINGS, R.string.nav_settings, Icons.Rounded.Settings),
)

@Composable
fun TelegramBottomBar(
    currentRoute: String?,
    onTabSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    planBadgeCount: Int = 0,
) {
    val scheme = MaterialTheme.colorScheme
    val pillColor = scheme.surfaceContainerHigh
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
                    .padding(VoxBottomBarStyle.INNER_PADDING_DP.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VoxBottomTabs.forEach { tab ->
                    val selected = currentRoute == tab.route
                    val badge = if (tab.route == VoxNavigation.PLAN) planBadgeCount else 0
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        BottomTabItem(
                            tab = tab,
                            selected = selected,
                            badgeCount = badge,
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
    badgeCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val label = stringResource(tab.labelRes)
    val contentColor = if (selected) scheme.primary else scheme.onSurfaceVariant
    val selectedFill = if (selected) {
        scheme.primary.copy(alpha = VoxBottomBarStyle.SELECTED_SCRIM_ALPHA)
    } else {
        scheme.primary.copy(alpha = 0f)
    }
    val interaction = remember { MutableInteractionSource() }
    val a11yLabel = if (badgeCount > 0) "$label, $badgeCount" else label

    Column(
        modifier = modifier
            .heightIn(min = VoxBottomBarStyle.MIN_TOUCH_TARGET_DP.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Tab
                this.selected = selected
                contentDescription = a11yLabel
            }
            // Clip BEFORE clickable so ripple + selected fill stay pill-shaped.
            .clip(TabShape)
            .background(selectedFill)
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true, color = scheme.primary),
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(
                horizontal = 12.dp,
                vertical = VoxBottomBarStyle.INNER_PADDING_DP.dp,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = tab.icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(VoxBottomBarStyle.ICON_SIZE_DP.dp),
            )
            if (badgeCount > 0) {
                val badgeText = if (badgeCount > 99) "99+" else badgeCount.toString()
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 6.dp, y = (-4).dp)
                        .background(BadgeBackground, CircleShape)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = badgeText,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(VoxBottomBarStyle.ICON_LABEL_GAP_DP.dp))
        Text(
            text = label,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Clip,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = VoxBottomBarStyle.LABEL_SP.sp,
            ),
        )
    }
}
