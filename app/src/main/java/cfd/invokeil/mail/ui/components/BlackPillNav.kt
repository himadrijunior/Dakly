package cfd.invokeil.mail.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import cfd.invokeil.mail.core.datastore.DaklyNavStyle
import cfd.invokeil.mail.ui.theme.LocalAppearance
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors

/**
 * Floating black pill bottom nav (§4.5) + separate gradient compose FAB.
 * Nav: capsule, 64dp, left-aligned 20dp margin; active icon white inner pill;
 * red unread badge on Mail. FAB: 60dp round, brand gradient, bottom-right.
 */

enum class NavTab(val label: String) { MAIL("Mail"), CALENDAR("Calendar"), DRIVE("Drive"), MORE("More") }

@Composable
fun BlackPillNav(
    selected: NavTab,
    unreadCount: Int,
    onSelect: (NavTab) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val x = LocalDaklyExtraColors.current
    val appearance = LocalAppearance.current
    if (appearance.navStyle == DaklyNavStyle.HIDDEN) return

    val showLabels = appearance.navStyle == DaklyNavStyle.LABELED

    Surface(
        modifier = modifier
            .shadow(elevation = 14.dp, shape = RoundedCornerShape(50), spotColor = Color.Black.copy(alpha = 0.35f))
            .clip(RoundedCornerShape(50)),
        color = x.navPill,
        shape = RoundedCornerShape(50),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(8.dp),
        ) {
            listOf(NavTab.MAIL, NavTab.CALENDAR, NavTab.DRIVE, NavTab.MORE).forEach { tab ->
                val isSel = tab == selected
                val pillBg by animateColorAsState(
                    targetValue = if (isSel) Color.White.copy(alpha = 0.16f) else Color.Transparent,
                    animationSpec = tween(200),
                    label = "navPillBg",
                )
                val iconTint by animateColorAsState(
                    targetValue = if (isSel) x.navOnPill else x.navOnPillMuted,
                    animationSpec = tween(200),
                    label = "navIconTint",
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (isSel) 1.06f else 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                    label = "navIconScale",
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(enabled = enabled) { onSelect(tab) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(pillBg)
                            .padding(horizontal = 8.dp, vertical = 5.dp)
                            .scale(iconScale),
                    ) {
                        when (tab) {
                            NavTab.MAIL -> NavBadge(
                                icon = IconsDakly.inboxFilled,
                                showBadge = true,
                                count = unreadCount,
                                tint = iconTint,
                            )
                            NavTab.CALENDAR -> NavIcon(IconsDakly.calendar, iconTint)
                            NavTab.DRIVE -> NavIcon(IconsDakly.drive, iconTint)
                            NavTab.MORE -> NavIcon(IconsDakly.more, iconTint)
                        }
                    }
                    if (showLabels) {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            tab.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = iconTint,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NavIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color) {
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
}

@Composable
private fun NavBadge(icon: androidx.compose.ui.graphics.vector.ImageVector, showBadge: Boolean, count: Int, tint: Color) {
    val x = LocalDaklyExtraColors.current
    Box {
        NavIcon(icon, tint)
        AnimatedVisibility(
            visible = showBadge && count > 0,
            enter = scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn(),
            exit = scaleOut() + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 6.dp, y = (-4).dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(x.badgeUnread)
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(
                    if (count > 99) "+99" else count.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                )
            }
        }
    }
}

/** Round gradient compose FAB (§4.5): 60dp, always on mail screens. */
@Composable
fun ComposeFab(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val x = LocalDaklyExtraColors.current
    val monochrome = LocalAppearance.current.accent == cfd.invokeil.mail.core.datastore.DaklyAccent.MONOCHROME
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.91f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "fabScale",
    )

    Box(
        modifier = modifier
            .scale(scale)
            .size(60.dp)
            .shadow(elevation = 10.dp, shape = CircleShape, spotColor = x.accentSolid.copy(alpha = 0.35f))
            .clip(CircleShape)
            .background(brush = if (monochrome) androidx.compose.ui.graphics.SolidColor(x.accentSolid) else x.brandGradient)
            .clickable(interactionSource = interactionSource, indication = null) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Icon(IconsDakly.compose, contentDescription = "Compose", tint = x.onAccentSolid, modifier = Modifier.size(24.dp))
    }
}

/** Top bar: 44dp filter circle + search pill + account avatar (§4.4). */
@Composable
fun SearchPillTopBar(
    title: String,
    accountInitial: String,
    unreadCount: Int,
    onSearchTap: () -> Unit,
    onMenuTap: () -> Unit,
    onAccountTap: () -> Unit,
    modifier: Modifier = Modifier,
    showTitle: Boolean = true,
) {
    val x = LocalDaklyExtraColors.current
    Column(modifier = modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // filter/menu circle (white per reference)
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable { onMenuTap() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(IconsDakly.tune, contentDescription = "Filters and drawer", tint = MaterialTheme.colorScheme.onSurface)
            }
            // search pill
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable { onSearchTap() }
                    .padding(horizontal = 12.dp),
            ) {
                Icon(IconsDakly.search, contentDescription = null, tint = x.textSecondary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Search in mail", style = MaterialTheme.typography.bodyMedium, color = x.textTertiary)
            }
            // account avatar button (accent bg + initial)
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(x.accentSolid)
                    .clickable { onAccountTap() },
                contentAlignment = Alignment.Center,
            ) {
                Text(accountInitial, color = x.onAccentSolid, style = MaterialTheme.typography.titleSmall)
            }
        }
        if (showTitle) {
            Spacer(Modifier.height(14.dp))
            Text(
                title,
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}
