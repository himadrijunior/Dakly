package cfd.invokeil.mail.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cfd.invokeil.mail.core.common.TimeFormat
import cfd.invokeil.mail.core.datastore.AppearanceSettings
import cfd.invokeil.mail.data.local.EmailEntity
import cfd.invokeil.mail.ui.theme.LocalAppearance
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import cfd.invokeil.mail.ui.theme.LocalDaklyShapes
import cfd.invokeil.mail.ui.theme.LocalDaklyTypeExtras

/**
 * Email row inside a white card (§4.1): avatar, sender + time, subject,
 * preview, unread dot right of time, attachment tile, star, smart pill.
 * Rows in a time group share one card with hairline dividers inset at text.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EmailRow(
    email: EmailEntity,
    modifier: Modifier = Modifier,
    appearance: AppearanceSettings = LocalAppearance.current,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    selected: Boolean = false,
    selectionMode: Boolean = false,
    showStar: Boolean = true,
    onStarTap: (() -> Unit)? = null,
    extraTrailing: (@Composable () -> Unit)? = null,
) {
    val x = LocalDaklyExtraColors.current
    val t = LocalDaklyTypeExtras.current
    val showAvatar = appearance.showAvatars
    val unread = !email.seen

    val rowDescription = buildString {
        if (unread) append("Unread, ")
        append("from ${email.fromName ?: email.fromEmail ?: "unknown"}, ${email.subject}, ${TimeFormat.rowTime(email.receivedAt)}")
    }

    Row(
        verticalAlignment = Alignment.Top,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(0.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongPress)
            .semantics { contentDescription = rowDescription }
            .padding(horizontal = 16.dp, vertical = appearance.rowPaddingDp.dp),
    ) {
        if (selectionMode) {
            // selection checkbox replaces the avatar (screen 13)
            Box(
                modifier = Modifier
                    .padding(end = 12.dp)
                    .size(appearance.avatarSizeDp.dp)
                    .clip(CircleShape)
                    .background(if (selected) x.accentSolid else x.surfaceSunken),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(IconsDakly.copy, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        } else if (showAvatar) {
            InitialAvatar(
                name = email.fromName,
                email = email.fromEmail,
                sizeDp = appearance.avatarSizeDp,
                modifier = Modifier.padding(end = 12.dp),
            )
        }
        Column(Modifier.weight(1f)) {
            // sender + time + unread dot
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    email.fromName ?: email.fromEmail ?: "",
                    style = if (unread) t.rowSenderUnread else t.rowSenderRead,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    TimeFormat.rowTime(email.receivedAt),
                    style = t.rowTime,
                    color = x.textSecondary,
                )
                if (unread) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(x.accentSolid),
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            // subject (+ attachment tile right)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    email.subject,
                    style = if (unread) t.rowSubjectUnread else t.rowSubjectRead,
                    color = if (unread) MaterialTheme.colorScheme.onSurface else x.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (email.hasAttachment) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(x.surfaceSunken),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (extraTrailing == null) IconsDakly.image else IconsDakly.attach,
                            contentDescription = null,
                            tint = x.textSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            // preview line(s)
            if (appearance.previewLines > 0 && email.preview.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    email.preview,
                    style = t.rowPreview,
                    color = x.textSecondary,
                    maxLines = appearance.previewLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            extraTrailing?.invoke()
        }
        if (showStar && !selectionMode) {
            Spacer(Modifier.width(8.dp))
            Icon(
                if (email.flagged) IconsDakly.starFilled else IconsDakly.star,
                contentDescription = if (email.flagged) "Starred" else "Star",
                tint = if (email.flagged) androidx.compose.ui.graphics.Color(0xFFF59E0B) else x.textTertiary,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(22.dp)
                    .clickable(enabled = onStarTap != null) { onStarTap?.invoke() },
            )
        }
    }
}

/** Soft-blue smart-action pill (§4.3) — one per row maximum. */
@Composable
fun SmartPill(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val x = LocalDaklyExtraColors.current
    val t = LocalDaklyTypeExtras.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(x.smartPillBg)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 9.dp),
    ) {
        Text(
            label,
            style = t.smartPill,
            color = x.smartPillText,
        )
    }
}

/** Hairline between rows inside a shared card, inset to text start (§4.1). */
@Composable
fun RowHairline() {
    val x = LocalDaklyExtraColors.current
    HorizontalDivider(
        modifier = Modifier.padding(start = 72.dp),
        thickness = 1.dp,
        color = x.divider,
    )
}
