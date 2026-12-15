package cfd.invokeil.mail.feature.mailbox

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import cfd.invokeil.mail.R
import cfd.invokeil.mail.core.common.AvatarColors
import cfd.invokeil.mail.data.local.MailboxEntity
import cfd.invokeil.mail.feature.inbox.InboxViewModel
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.InitialAvatar
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors

/**
 * Screen 08 — Mailbox drawer / account switcher: accounts, role mailboxes
 * with counts, custom folders, storage meter, Settings + Customize entries.
 * Rendered as an in-place overlay (Stitch full-panel design).
 */
@Composable
fun MailboxDrawer(
    ui: InboxViewModel.UiState,
    onSelectMailbox: (MailboxEntity) -> Unit,
    onSettings: () -> Unit,
    onCustomize: () -> Unit,
    onDraftsOutbox: () -> Unit,
    onAddAccount: () -> Unit,
    onDismiss: () -> Unit,
) {
    val x = LocalDaklyExtraColors.current
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.32f))
            .clickable { onDismiss() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .width(310.dp)
                .background(MaterialTheme.colorScheme.background)
                .clickable(enabled = false) { }
                .padding(vertical = 24.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            // brand header (Dakly only — no Mailflare branding on the app face)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(R.drawable.ic_dakly_logo),
                    contentDescription = null,
                    modifier = Modifier.size(34.dp).padding(start = 20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    "Dakly",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 4.dp),
                )
                Spacer(Modifier.weight(1f))
                Icon(
                    IconsDakly.close,
                    contentDescription = "Close drawer",
                    tint = x.textSecondary,
                    modifier = Modifier
                        .padding(end = 20.dp)
                        .size(30.dp)
                        .clip(CircleShape)
                        .clickable { onDismiss() }
                        .padding(5.dp),
                )
            }
            Spacer(Modifier.height(18.dp))

            // account cards
            ui.accounts.forEach { account ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable { }
                        .padding(12.dp),
                ) {
                    InitialAvatar(account.displayName, account.email, 40)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(account.displayName, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(account.email, style = MaterialTheme.typography.labelMedium, color = x.textSecondary)
                        Text(account.serverUrl.removePrefix("https://"), style = MaterialTheme.typography.labelSmall, color = x.textTertiary)
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onAddAccount() }
                    .padding(12.dp),
            ) {
                Icon(IconsDakly.dns, contentDescription = null, tint = x.accentSolid, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text("Add account", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.height(16.dp))

            // role mailboxes
            ui.roleMailboxes.forEach { mb ->
                DrawerRow(
                    icon = roleIcon(mb.role),
                    title = mailboxTitle(mb),
                    count = mb.unreadEmails.toInt(),
                    onClick = { onSelectMailbox(mb) },
                    selected = ui.currentMailbox?.id == mb.id,
                )
            }
            Spacer(Modifier.height(12.dp))
            Text("Folders", style = MaterialTheme.typography.labelMedium, color = x.textSecondary, modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
            ui.customFolders.forEach { mb ->
                DrawerRow(
                    icon = IconsDakly.folder,
                    title = mb.name,
                    count = mb.unreadEmails.toInt(),
                    onClick = { onSelectMailbox(mb) },
                    selected = ui.currentMailbox?.id == mb.id,
                )
            }
            Spacer(Modifier.height(16.dp))

            TextButton(IconsDakly.drafts, "Drafts & Outbox", onDraftsOutbox)
            TextButton(IconsDakly.settings, "Settings", onSettings)
            TextButton(IconsDakly.tune, "Customize inbox", onCustomize)
        }
    }
}

@Composable
private fun TextButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val x = LocalDaklyExtraColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = x.textSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun TextButton(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(icon, label, onClick, modifier)
}

@Composable
private fun DrawerRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    count: Int,
    onClick: () -> Unit,
    selected: Boolean,
) {
    val x = LocalDaklyExtraColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) x.accentContainerTint else Color.Transparent)
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) x.accentSolid else x.textSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            color = if (selected) x.accentSolid else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (count > 0) {
            Text("$count", style = MaterialTheme.typography.labelMedium, color = x.textSecondary)
        }
    }
}

private fun roleIcon(role: String?) = when (role) {
    "inbox" -> IconsDakly.inbox
    "drafts" -> IconsDakly.drafts
    "sent" -> IconsDakly.sent
    "archive" -> IconsDakly.archive
    "junk" -> IconsDakly.junk
    "trash" -> IconsDakly.trash
    else -> IconsDakly.folder
}

private fun mailboxTitle(mb: MailboxEntity): String = when (mb.role) {
    "inbox" -> "Inbox"
    "drafts" -> "Drafts"
    "sent" -> "Sent"
    "archive" -> "Archive"
    "junk" -> "Junk"
    "trash" -> "Trash"
    else -> mb.name
}
