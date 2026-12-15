package cfd.invokeil.mail.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import cfd.invokeil.mail.core.datastore.AppearanceRepository
import cfd.invokeil.mail.core.datastore.AppearanceSettings
import cfd.invokeil.mail.core.datastore.DaklyAccent
import cfd.invokeil.mail.core.datastore.DaklyCorner
import cfd.invokeil.mail.core.datastore.DaklyDensity
import cfd.invokeil.mail.core.datastore.DaklyNavStyle
import cfd.invokeil.mail.core.datastore.DaklyThemeMode
import cfd.invokeil.mail.core.datastore.SwipeAction
import cfd.invokeil.mail.data.local.AccountEntity
import cfd.invokeil.mail.data.local.EmailEntity
import cfd.invokeil.mail.data.local.MailboxEntity
import cfd.invokeil.mail.data.repository.AccountRepository
import cfd.invokeil.mail.data.repository.EmailRepository
import cfd.invokeil.mail.data.repository.MailboxData
import cfd.invokeil.mail.data.repository.SmartActions
import cfd.invokeil.mail.ui.components.BundleCard
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.DaklyModalSheet
import cfd.invokeil.mail.ui.components.DaklySegmented
import cfd.invokeil.mail.ui.components.DaklySlider
import cfd.invokeil.mail.ui.components.DaklySwitch
import cfd.invokeil.mail.ui.components.EmailRow
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.SearchPillTopBar
import cfd.invokeil.mail.ui.components.SectionLabel
import cfd.invokeil.mail.ui.components.SettingsHeader
import cfd.invokeil.mail.ui.components.SmartPill
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import cfd.invokeil.mail.ui.theme.LocalDaklyShapes
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Screen 35 — Appearance Studio. Every §7 variable, live preview at top,
 * changes apply instantly and persist to DataStore. No "Apply" button
 * anywhere (owner decision).
 *
 * Live-preview honesty (zero fake data): the miniature inbox renders the
 * user's REAL cached inbox rows straight from Room — the same EmailEntity
 * rows, bundle cards and top-bar chrome the real inbox screen renders.
 * Until a first sync has populated the cache (or with no account at all)
 * it falls back to neutral skeleton bars. Never invented senders, subjects,
 * codes, times or counts.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class AppearanceViewModel @Inject constructor(
    private val appearance: AppearanceRepository,
    accountRepository: AccountRepository,
    emailRepository: EmailRepository,
    private val mailboxData: MailboxData,
) : ViewModel() {
    val settings = appearance.settings

    /** Real current account — same pick rule as the inbox (first usable). */
    val account: StateFlow<AccountEntity?> = accountRepository.observeAccounts()
        .map { accounts -> accounts.firstOrNull { !it.needsReauth } ?: accounts.firstOrNull() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Real cached inbox for the preview: the role-inbox mailbox, its rows and
     * one unread custom-folder bundle (same rule as the inbox bundle cards).
     * Passive Room observation only — the studio never triggers a sync.
     * Re-queried each time the screen becomes visible, so counts are fresh.
     */
    val preview: StateFlow<PreviewInbox> = account
        .map { acc ->
            if (acc == null) null
            else Triple(
                acc,
                mailboxData.roleMailbox(acc.accountId, "inbox"),
                mailboxData.mailboxesFor(acc.accountId).second,
            )
        }
        .flatMapLatest { seed ->
            val inbox = seed?.second ?: return@flatMapLatest flowOf(PreviewInbox())
            val customFolders = seed.third
            emailRepository.observeMailbox(inbox.id).map { rows ->
                PreviewInbox(
                    mailbox = inbox,
                    rows = rows,
                    bundle = customFolders.filter { it.unreadEmails > 0 }.firstOrNull(),
                )
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PreviewInbox())

    fun titleFor(mb: MailboxEntity): String = mailboxData.titleFor(mb)

    fun update(transform: (AppearanceSettings) -> AppearanceSettings) = viewModelScope.launch {
        appearance.update(transform)
    }

    fun reset() = viewModelScope.launch { appearance.resetToDefaults() }
}

/** Live-preview inputs: the real cached role-inbox mailbox, its rows, one unread bundle. */
data class PreviewInbox(
    val mailbox: MailboxEntity? = null,
    val rows: List<EmailEntity> = emptyList(),
    val bundle: MailboxEntity? = null,
)

@Composable
fun AppearanceStudioScreen(nav: NavController) {
    val vm: AppearanceViewModel = hiltViewModel()
    val s by vm.settings.collectAsState()
    val account by vm.account.collectAsState()
    val preview by vm.preview.collectAsState()
    val x = LocalDaklyExtraColors.current
    var pickerSlot by remember { mutableStateOf<String?>(null) }
    var confirmReset by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        SettingsHeader("Appearance studio", onBack = { nav.popBackStack() })

        // ------------------------------------------------ live preview
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StudioPreviewCard(
                s = s,
                account = account,
                preview = preview,
                mailboxTitle = preview.mailbox?.let { vm.titleFor(it) },
            )
        }

        SectionLabel("Theme")
        Column(Modifier.padding(horizontal = 20.dp)) {
            DaklyCard {
                Column(Modifier.padding(16.dp)) {
                    DaklySegmented(
                        options = listOf("Light", "Dark", "System", "AMOLED"),
                        selected = when (s.theme) {
                            DaklyThemeMode.LIGHT -> 0
                            DaklyThemeMode.DARK -> 1
                            DaklyThemeMode.SYSTEM -> 2
                            DaklyThemeMode.AMOLED -> 3
                        },
                    ) { idx -> vm.update { it.copy(theme = DaklyThemeMode.entries[idx]) } }
                }
            }
        }

        SectionLabel("Accent")
        Column(Modifier.padding(horizontal = 20.dp)) {
            DaklyCard {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    AccentSwatches(s.accent) { pick -> vm.update { it.copy(accent = pick) } }
                }
            }
        }

        SectionLabel("Layout")
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DaklyCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Density", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    DaklySegmented(
                        options = listOf("Comfortable", "Compact"),
                        selected = if (s.density == DaklyDensity.COMFORTABLE) 0 else 1,
                    ) { idx -> vm.update { it.copy(density = DaklyDensity.entries[idx]) } }

                    ToggleLine("Priority section", s.showPriority) { v -> vm.update { it.copy(showPriority = v) } }
                    ToggleLine("Category chips & bundles", s.showCategories) { v -> vm.update { it.copy(showCategories = v) } }
                    ToggleLine("Sender avatars", s.showAvatars) { v -> vm.update { it.copy(showAvatars = v) } }

                    Text("Preview lines", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    DaklySegmented(
                        options = listOf("1", "2", "None"),
                        selected = when (s.previewLines) {
                            1 -> 0; 2 -> 1; 0 -> 2; else -> 0
                        },
                    ) { idx -> vm.update { it.copy(previewLines = listOf(1, 2, 0)[idx]) } }
                }
            }
        }

        SectionLabel("Typography & shape")
        Column(Modifier.padding(horizontal = 20.dp)) {
            DaklyCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Font size", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    DaklySlider(
                        value = s.fontScale,
                        onValueChange = { v -> vm.update { it.copy(fontScale = (Math.round(v * 10.0) / 10.0).toFloat()) } },
                        valueLabel = "${(s.fontScale * 100).toInt()}%",
                        range = 0.9f..1.2f,
                    )
                    Text("Corners", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    DaklySegmented(
                        options = listOf("Soft 28", "Default 24", "Sharp 12"),
                        selected = when (s.cornerStyle) {
                            DaklyCorner.SOFT -> 0
                            DaklyCorner.DEFAULT -> 1
                            DaklyCorner.SHARP -> 2
                        },
                    ) { idx -> vm.update { it.copy(cornerStyle = DaklyCorner.entries[idx]) } }
                    Text("Bottom nav", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    DaklySegmented(
                        options = listOf("Icons", "Labeled", "Hidden"),
                        selected = when (s.navStyle) {
                            DaklyNavStyle.ICONS -> 0
                            DaklyNavStyle.LABELED -> 1
                            DaklyNavStyle.HIDDEN -> 2
                        },
                    ) { idx -> vm.update { it.copy(navStyle = DaklyNavStyle.entries[idx]) } }
                }
            }
        }

        SectionLabel("Swipe actions")
        Column(Modifier.padding(horizontal = 20.dp)) {
            DaklyCard {
                Column(Modifier.padding(vertical = 4.dp)) {
                    SwipeRow("Right short", s.swipeRightShort) { pickerSlot = "rs" }
                    SwipeRow("Right long", s.swipeRightLong) { pickerSlot = "rl" }
                    SwipeRow("Left short", s.swipeLeftShort) { pickerSlot = "ls" }
                    SwipeRow("Left long", s.swipeLeftLong) { pickerSlot = "ll" }
                }
            }
        }

        SectionLabel("Send safety")
        Column(Modifier.padding(horizontal = 20.dp)) {
            DaklyCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text("Undo-send window", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    DaklySegmented(
                        options = listOf("Off", "5s", "8s", "15s"),
                        selected = when (s.undoSendSeconds) {
                            0 -> 0; 5 -> 1; 8 -> 2; 15 -> 3; else -> 2
                        },
                    ) { idx -> vm.update { it.copy(undoSendSeconds = listOf(0, 5, 8, 15)[idx]) } }
                    ToggleLine("Confirm before trash", s.confirmTrash) { v -> vm.update { it.copy(confirmTrash = v) } }
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        Column(Modifier.padding(horizontal = 20.dp)) {
            TextButton(
                onClick = { confirmReset = true },
            ) {
                Text("Reset to defaults", color = x.error, style = MaterialTheme.typography.labelLarge)
            }
        }
        Spacer(Modifier.height(32.dp))
    }

    // Swipe action picker sheet
    DaklyModalSheet(visible = pickerSlot != null, onDismiss = { pickerSlot = null }, title = "Choose action") {
        listOf(
            "Archive", "Flag", "Trash", "Mark read", "Move", "None",
        ).forEachIndexed { idx, label ->
            val action = SwipeAction.entries[idx]
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        val slot = pickerSlot ?: return@clickable
                        vm.update {
                            when (slot) {
                                "rs" -> it.copy(swipeRightShort = action)
                                "rl" -> it.copy(swipeRightLong = action)
                                "ls" -> it.copy(swipeLeftShort = action)
                                else -> it.copy(swipeLeftLong = action)
                            }
                        }
                        pickerSlot = null
                    }
                    .padding(horizontal = 8.dp, vertical = 14.dp),
            ) {
                Box(
                    Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(swipeColor(action)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(swipeIcon(action), contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(14.dp))
                Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset appearance?") },
            text = { Text("Theme, accent, density, swipes and every layout option go back to the defaults.") },
            confirmButton = {
                TextButton(onClick = { vm.reset(); confirmReset = false }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ToggleLine(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        DaklySwitch(checked, onChange)
    }
}

@Composable
private fun SwipeRow(slot: String, action: SwipeAction, onPick: () -> Unit) {
    val x = LocalDaklyExtraColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onPick() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(swipeColor(action)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(swipeIcon(action), contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(slot, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        Text(actionName(action), style = MaterialTheme.typography.labelMedium, color = x.textSecondary)
    }
}

private fun actionName(a: SwipeAction): String = when (a) {
    SwipeAction.ARCHIVE -> "Archive"
    SwipeAction.FLAG -> "Flag"
    SwipeAction.TRASH -> "Trash"
    SwipeAction.READ -> "Mark read"
    SwipeAction.MOVE -> "Move"
    SwipeAction.NONE -> "None"
}

@Composable
private fun swipeColor(a: SwipeAction): Color {
    val x = LocalDaklyExtraColors.current
    return when (a) {
        SwipeAction.ARCHIVE -> x.swipeArchive
        SwipeAction.FLAG -> x.swipeFlag
        SwipeAction.TRASH -> x.swipeTrash
        SwipeAction.READ -> x.swipeRead
        SwipeAction.MOVE -> x.swipeMove
        SwipeAction.NONE -> x.textTertiary
    }
}

private fun swipeIcon(a: SwipeAction) = when (a) {
    SwipeAction.ARCHIVE -> IconsDakly.archive
    SwipeAction.FLAG -> IconsDakly.starFilled
    SwipeAction.TRASH -> IconsDakly.trash
    SwipeAction.READ -> IconsDakly.markRead
    SwipeAction.MOVE -> IconsDakly.move
    SwipeAction.NONE -> IconsDakly.block
}

/** §1.6 accent solids — fixed token values; the logo itself never recolors. */
private val ACCENT_SOLIDS = listOf(
    DaklyAccent.DAKLY to Color(0xFF0A5AF6),
    DaklyAccent.EMERALD to Color(0xFF0E9F6E),
    DaklyAccent.VIOLET to Color(0xFF7C5CFC),
    DaklyAccent.AMBER to Color(0xFFD97706),
    DaklyAccent.ROSE to Color(0xFFE11D63),
    DaklyAccent.MONOCHROME to Color(0xFF0B0D10),
)

@Composable
private fun AccentSwatches(current: DaklyAccent, onPick: (DaklyAccent) -> Unit) {
    ACCENT_SOLIDS.forEach { (accent, solid) ->
        val selected = accent == current
        val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val color = if (accent == DaklyAccent.MONOCHROME && dark) Color(0xFFF5F7FA) else solid
        Box(
            modifier = Modifier
                .size(40.dp)
                .then(
                    if (selected) Modifier.border(2.5.dp, MaterialTheme.colorScheme.onBackground, CircleShape) else Modifier,
                )
                .padding(if (selected) 3.dp else 0.dp)
                .clip(CircleShape)
                .background(color)
                .clickable { onPick(accent) },
        )
    }
}

private fun Color.luminance(): Float = (0.299f * red + 0.587f * green + 0.114f * blue)

/**
 * The studio's live preview: a miniature of the REAL inbox rendered with the
 * same composables and the same Room data the inbox screen uses — real top
 * bar, real bundle card, real rows (theme, density, avatars, preview lines,
 * categories, corners, accent all reflect instantly; DESIGN_SYSTEM §7).
 * No cached rows yet → neutral skeleton bars. No sample content anywhere.
 */
@Composable
private fun StudioPreviewCard(
    s: AppearanceSettings,
    account: AccountEntity?,
    preview: PreviewInbox,
    mailboxTitle: String?,
) {
    val x = LocalDaklyExtraColors.current

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Real top-bar chrome, real account initial, real unread count.
        SearchPillTopBar(
            title = mailboxTitle ?: "",
            showTitle = mailboxTitle != null,
            accountInitial = account?.email?.takeIf { it.isNotEmpty() }?.first()?.uppercase() ?: "?",
            unreadCount = preview.rows.count { !it.seen },
            onSearchTap = {},
            onMenuTap = {},
            onAccountTap = {},
        )

        if (s.showCategories) {
            val bundle = preview.bundle
            if (bundle != null) {
                // Real bundle card: actual unread custom folder from the cache.
                BundleCard(
                    name = bundle.name.replaceFirstChar { it.uppercase() },
                    preview = "${bundle.unreadEmails} unread",
                    newCount = bundle.unreadEmails.toInt(),
                    icon = IconsDakly.folder,
                    onClick = {},
                )
            } else {
                SkeletonBundleChip()
            }
        }

        if (preview.rows.isEmpty()) {
            // Cache not populated yet → neutral skeleton bars (§4.12 tokens).
            repeat(2) { SkeletonRowCard(s) }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                preview.rows.take(3).forEach { email ->
                    // Same on-device pill detection as the inbox row.
                    val pill = remember(email.id, email.preview, email.subject) { SmartActions.detect(email) }
                    Surface(
                        shape = RoundedCornerShape(s.cardRadiusDp.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        EmailRow(
                            email = email,
                            appearance = s,
                            onClick = {},
                            onLongPress = {},
                            showStar = false,
                            extraTrailing = if (pill != null) {
                                {
                                    Spacer(Modifier.height(8.dp))
                                    SmartPill(
                                        label = when (pill) {
                                            is SmartActions.Pill.CopyCode -> pill.label
                                            is SmartActions.Pill.TrackPackage -> pill.label
                                            is SmartActions.Pill.AddToCalendar -> pill.label
                                            is SmartActions.Pill.ViewAttachment -> pill.label
                                            is SmartActions.Pill.Unsubscribe -> pill.label
                                        },
                                        onClick = {},
                                    )
                                }
                            } else null,
                        )
                    }
                }
            }
        }

        // Mini black pill nav (chrome preview of the navStyle setting)
        if (s.navStyle != DaklyNavStyle.HIDDEN) {
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .fillMaxWidth(0.72f)
                    .clip(RoundedCornerShape(50))
                    .background(x.navPill)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Icon(IconsDakly.mailFilled, contentDescription = null, tint = x.navOnPill, modifier = Modifier.size(18.dp))
                    Icon(IconsDakly.calendar, contentDescription = null, tint = x.navOnPillMuted, modifier = Modifier.size(18.dp))
                    Icon(IconsDakly.drive, contentDescription = null, tint = x.navOnPillMuted, modifier = Modifier.size(18.dp))
                    Icon(IconsDakly.more, contentDescription = null, tint = x.navOnPillMuted, modifier = Modifier.size(18.dp))
                    if (s.navStyle == DaklyNavStyle.LABELED) {
                        Text("Mail", style = MaterialTheme.typography.labelSmall, color = x.navOnPill)
                    }
                }
            }
        }
    }
}

/** Neutral skeleton row card (§4.12): bars only — no text, no invented content. */
@Composable
private fun SkeletonRowCard(s: AppearanceSettings) {
    val x = LocalDaklyExtraColors.current
    Surface(
        shape = RoundedCornerShape(s.cardRadiusDp.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = s.rowPaddingDp.dp),
        ) {
            if (s.showAvatars) {
                Box(
                    Modifier
                        .size(s.avatarSizeDp.dp)
                        .clip(CircleShape)
                        .background(x.surfaceSunken),
                )
                Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SkeletonBar(widthFraction = 0.45f, height = 13.dp)
                SkeletonBar(widthFraction = 0.85f, height = 12.dp)
                if (s.previewLines > 0) SkeletonBar(widthFraction = 0.62f, height = 11.dp)
            }
        }
    }
}

/** Neutral skeleton bundle chip: circle + bars + pill bar, matching BundleCard's silhouette. */
@Composable
private fun SkeletonBundleChip() {
    val x = LocalDaklyExtraColors.current
    Surface(
        shape = LocalDaklyShapes.current.card,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(16.dp),
        ) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(x.surfaceSunken),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                SkeletonBar(widthFraction = 0.4f, height = 13.dp)
                SkeletonBar(widthFraction = 0.65f, height = 11.dp)
            }
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier
                    .size(width = 54.dp, height = 22.dp)
                    .clip(RoundedCornerShape(50))
                    .background(x.surfaceSunken),
            )
        }
    }
}

@Composable
private fun SkeletonBar(widthFraction: Float, height: Dp) {
    val x = LocalDaklyExtraColors.current
    Box(
        Modifier
            .fillMaxWidth(widthFraction)
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(x.surfaceSunken),
    )
}
