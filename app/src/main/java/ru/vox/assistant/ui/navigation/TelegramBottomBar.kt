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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.ChatBubble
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
val VoxBottomBarContentGap = 88.dp

private val PillShape = RoundedCornerShape(percent = 50)
private val TelegramAccent = Color(0xFF4EA4F6)
private val PillBackgroundDark = Color(0xE61E2C3A)
private val PillBorderDark = Color(0x33FFFFFF)
private val SelectedPillTintDark = Color(0xFF2B3E50)
private val UnselectedContentDark = Color(0xFFE8EEF4)
private val BadgeBackground = Color(0xFFE53935)

data class BottomTab(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
)

val VoxBottomTabs: List<BottomTab> = listOf(
    BottomTab(VoxNavigation.CHAT, R.string.nav_chat, Icons.Rounded.ChatBubble),
    BottomTab(VoxNavigation.PLAN, R.string.nav_plan, Icons.AutoMirrored.Rounded.EventNote),
    BottomTab(VoxNavigation.SETTINGS, R.string.nav_settings, Icons.Rounded.Settings),
)

@Composable
fun TelegramBottomBar(
    currentRoute: String?,
    onTabSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
    planBadgeCount: Int = 0,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = PillShape,
            color = PillBackgroundDark,
            shadowElevation = 10.dp,
            tonalElevation = 0.dp,
            border = BorderStroke(1.dp, PillBorderDark),
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth()
                .semantics {
                    contentDescription = "Нижнее меню"
                },
        ) {
            Row(
                modifier = Modifier
                    .padding(horizontal = 6.dp, vertical = 6.dp)
                    .height(64.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VoxBottomTabs.forEach { tab ->
                    val selected = currentRoute == tab.route
                    val badge = if (tab.route == VoxNavigation.PLAN) planBadgeCount else 0
                    BottomTabItem(
                        tab = tab,
                        selected = selected,
                        badgeCount = badge,
                        onClick = { onTabSelected(tab.route) },
                        modifier = Modifier.weight(1f),
                    )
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
    val label = stringResource(tab.labelRes)
    val contentColor = if (selected) TelegramAccent else UnselectedContentDark
    val interaction = remember { MutableInteractionSource() }
    val a11yLabel = if (badgeCount > 0) "$label, $badgeCount" else label

    Column(
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Tab
                this.selected = selected
                contentDescription = a11yLabel
            }
            .clickable(
                interactionSource = interaction,
                indication = ripple(bounded = true, color = TelegramAccent),
                role = Role.Tab,
                onClick = onClick,
            )
            .padding(horizontal = 2.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 56.dp, height = 32.dp)
                .background(
                    color = if (selected) SelectedPillTintDark else Color.Transparent,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = tab.icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(22.dp),
            )
            if (badgeCount > 0) {
                val badgeText = if (badgeCount > 99) "99+" else badgeCount.toString()
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 4.dp, y = (-2).dp)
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
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Clip,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
        )
    }
}
