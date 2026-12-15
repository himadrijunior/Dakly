package cfd.invokeil.mail.feature.inbox

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import cfd.invokeil.mail.core.common.TimeFormat
import cfd.invokeil.mail.core.datastore.SwipeAction
import cfd.invokeil.mail.data.local.EmailEntity
import cfd.invokeil.mail.data.repository.SmartActions
import cfd.invokeil.mail.feature.mailbox.MailboxDrawer
import cfd.invokeil.mail.feature.move.MoveSheet
import cfd.invokeil.mail.ui.components.*
import cfd.invokeil.mail.ui.navigation.Routes
import cfd.invokeil.mail.ui.navigation.UiBus
import cfd.invokeil.mail.ui.theme.LocalAppearance
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import kotlinx.coroutines.delay

/**
 * Screen 07 — Inbox (the reference look): pill search + account avatar,
 * "Primary" title, bundle cards, time-grouped white cards of rows, black pill
 * nav + gradient FAB, banners, multi-select mode (13), customize sheet (37).
 */
@Composable
fun InboxScreen(nav: NavController, vm: InboxViewModel) {
    val ui by vm.ui.collectAsState()
    val appearance by vm.appearance.collectAsState()
    val rows = vm.pager.collectAsLazyPagingItems()
    val x = LocalDaklyExtraColors.current
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()

    val moveRequest by UiBus.moveRequest.collectAsState()
    if (moveRequest != null) {
        MoveSheet(
            accountId = moveRequest!!.accountId,
            emailIds = moveRequest!!.emailIds,
            onDone = { vm.dismissSnackbar(); UiBus.consumeMove() },
            onDismiss = { UiBus.consumeMove() },
        )
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Column(Modifier.fillMaxSize()) {
            // ---------------------------------------------------------- top
            SearchPillTopBar(
                title = if (ui.selectionMode) "${ui.selectedIds.size} selected" else ui.title,
                accountInitial = ui.account?.email?.takeIf { it.isNotEmpty() }?.first()?.uppercase() ?: "?",
                unreadCount = ui.unreadTotal,
                onSearchTap = { nav.navigate(Routes.SEARCH) },
                onMenuTap = { if (ui.selectionMode) vm.exitSelection() else vm.openDrawer(true) },
                onAccountTap = { vm.openDrawer(true) },
            )
            Spacer(Modifier.height(12.dp))

            ReAuthBanner(visible = ui.reAuthBanner) {
                nav.navigate(Routes.RE_AUTH)
            }
            if (!ui.reAuthBanner) OfflineBanner(visible = ui.syncing && !ui.loaded)

            // --------------------------------------------------------- body
            AnimatedVisibility(
                visible = ui.selectionMode,
                enter = fadeIn() + slideInVertically { -it / 2 },
                exit = fadeOut() + slideOutVertically { -it / 2 },
            ) {
                MultiSelectBar(
                    count = ui.selectedIds.size,
                    onArchive = { vm.batchArchive() },
                    onFlag = { vm.batchFlag() },
                    onMove = { vm.batchMove() },
                    onMarkRead = { vm.batchMarkRead() },
                    onTrash = { vm.batchTrash() },
                    onExit = { vm.exitSelection() },
                )
            }

            val itemCount = rows.itemCount
            Box(Modifier.weight(1f)) {
                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.Top,
                    contentPadding = PaddingValues(bottom = 120.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // bundle cards (categories ON + unread folders exist)
                    if (appearance.showCategories && ui.bundles.isNotEmpty() && !ui.selectionMode) {
                        item(key = "bundles") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                ui.bundles.forEach { mb ->
                                    BundleCard(
                                        name = mb.name.replaceFirstChar { it.uppercase() },
                                        preview = "${mb.unreadEmails} unread",
                                        newCount = mb.unreadEmails.toInt(),
                                        icon = IconsDakly.folder,
                                        onClick = { vm.selectMailbox(mb) },
                                        modifier = Modifier.padding(horizontal = 20.dp),
                                    )
                                }
                            }
                        }
                    }

                    if (itemCount == 0 && ui.loaded && !ui.syncing) {
                        item(key = "empty") {
                            EmptyState(
                                icon = IconsDakly.mail,
                                headline = if (ui.empty) "No account connected" else "You're all caught up",
                                explanation = if (ui.empty)
                                    "Add your Mailflare server to start reading mail."
                                else
                                    "New mail arrives on your sync schedule. Compose something, or just enjoy the quiet.",
                                actionLabel = if (ui.empty) "Get started" else "Compose",
                                onAction = if (ui.empty) {
                                    { nav.navigate(Routes.WELCOME) }
                                } else {
                                    { nav.navigate(Routes.COMPOSE) }
                                },
                            )
                        }
                    }

                    // time-grouped rows: shared white 24dp card per group with inset hairlines
                    items(
                        count = itemCount,
                        key = rows.itemKey { it.id },
                    ) { index ->
                        val email = rows[index] ?: return@items
                        val group = TimeFormat.groupLabel(email.receivedAt)
                        val prevGroup = if (index > 0) rows.peek(index - 1)?.let { TimeFormat.groupLabel(it.receivedAt) } else null
                        val nextGroup = if (index + 1 < itemCount) rows.peek(index + 1)?.let { TimeFormat.groupLabel(it.receivedAt) } else null
                        val isFirstInGroup = group != prevGroup
                        val isLastInGroup = group != nextGroup
                        Column {
                            if (isFirstInGroup) {
                                Text(
                                    group,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = x.textSecondary,
                                    modifier = Modifier.padding(start = 24.dp, top = 14.dp, bottom = 6.dp),
                                )
                            }
                            SwipeEmailRow(
                                email = email,
                                vm = vm,
                                selected = ui.selectedIds.contains(email.id),
                                selectionMode = ui.selectionMode,
                                isFirstInGroup = isFirstInGroup,
                                isLastInGroup = isLastInGroup,
                                onOpen = {
                                    if (ui.selectionMode) vm.toggleSelection(email.id)
                                    else nav.navigate(Routes.messageDetail(email.id))
                                },
                                onLongPress = { vm.beginSelection(email.id) },
                                onCopyCode = { code ->
                                    clipboard.setText(AnnotatedString(code))
                                    vm.dismissSnackbar()
                                },
                            )
                        }
                    }
                }
            }
        }

        // --------------------------------------------------- nav + FAB + snackbar
        AnimatedVisibility(
            visible = !ui.selectionMode,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.fillMaxWidth(),
            ) {
                BlackPillNav(
                    selected = NavTab.MAIL,
                    unreadCount = ui.unreadTotal,
                    onSelect = { tab ->
                        when (tab) {
                            NavTab.MAIL -> vm.selectMailbox(ui.currentMailbox ?: ui.roleMailboxes.firstOrNull { it.role == "inbox" } ?: return@BlackPillNav)
                            NavTab.CALENDAR -> nav.navigate(Routes.CALENDAR)
                            NavTab.DRIVE -> nav.navigate(Routes.DRIVE)
                            NavTab.MORE -> vm.openDrawer(true)
                        }
                    },
                )
                ComposeFab(
                    onClick = { nav.navigate(Routes.COMPOSE) },
                )
            }
        }

        ui.snackbar?.let { message ->
            key(message) {
                LaunchedEffect(message) {
                    delay(5000)
                    vm.dismissSnackbar()
                }
                Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp)) {
                    DaklySnackbar(
                        message = message,
                        actionLabel = if (ui.snackbarAction != null) "Undo" else null,
                        onAction = ui.snackbarAction,
                        onDismiss = { vm.dismissSnackbar() },
                    )
                }
            }
        }

        if (ui.showDrawer) {
            MailboxDrawer(
                ui = ui,
                onSelectMailbox = { vm.selectMailbox(it) },
                onSettings = { vm.openDrawer(false); nav.navigate(Routes.SETTINGS) },
                onCustomize = { vm.openCustomize(true); vm.openDrawer(false) },
                onDraftsOutbox = { vm.openDrawer(false); nav.navigate(Routes.DRAFTS_OUTBOX) },
                onAddAccount = { vm.openDrawer(false); nav.navigate(Routes.SERVER_SETUP) },
                onDismiss = { vm.openDrawer(false) },
            )
        }

        if (ui.showCustomize) {
            CustomizeInboxSheet(
                onDone = { vm.openCustomize(false) },
                onMore = { vm.openCustomize(false); nav.navigate(Routes.APPEARANCE) },
            )
        }
    }
}

/** One swipeable row with smart pill + shared card per group. */
@Composable
private fun SwipeEmailRow(
    email: EmailEntity,
    vm: InboxViewModel,
    selected: Boolean,
    selectionMode: Boolean,
    isFirstInGroup: Boolean,
    isLastInGroup: Boolean,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onCopyCode: (String) -> Unit,
) {
    val appearance = LocalAppearance.current
    val x = LocalDaklyExtraColors.current
    val pill = remember(email.id, email.preview, email.subject) {
        SmartActions.detect(email)
    }
    val r = appearance.cardRadiusDp.dp
    val cardShape = RoundedCornerShape(
        topStart = if (isFirstInGroup) r else 0.dp,
        topEnd = if (isFirstInGroup) r else 0.dp,
        bottomStart = if (isLastInGroup) r else 0.dp,
        bottomEnd = if (isLastInGroup) r else 0.dp,
    )

    androidx.compose.material3.Surface(
        modifier = Modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth(),
        shape = cardShape,
        color = if (selected) x.accentContainerTint else MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
    ) {
        SwipeBox(
            shortAction = appearance.swipeRightShort,
            longAction = appearance.swipeRightLong,
            onAction = { vm.onRowSwipe(email.id, it) },
            enabled = !selectionMode,
            clipShape = cardShape,
        ) {
            Column {
                EmailRow(
                    email = email,
                    onClick = onOpen,
                    onLongPress = onLongPress,
                    selected = selected,
                    selectionMode = selectionMode,
                    onStarTap = { vm.starToggle(email.id) },
                    extraTrailing = if (pill != null) {
                        {
                            Spacer(Modifier.height(8.dp))
                            SmartPill(
                                label = when (pill) {
                                    is SmartActions.Pill.CopyCode -> pill.label
                                    is SmartActions.Pill.TrackPackage -> "Track package"
                                    is SmartActions.Pill.AddToCalendar -> "Add to calendar"
                                    is SmartActions.Pill.ViewAttachment -> "View attachment"
                                    is SmartActions.Pill.Unsubscribe -> "Unsubscribe"
                                },
                                onClick = {
                                    when (pill) {
                                        is SmartActions.Pill.CopyCode -> onCopyCode(pill.code)
                                        else -> onOpen()
                                    }
                                },
                            )
                        }
                    } else null,
                )
                if (!isLastInGroup) {
                    HorizontalDivider(
                        color = x.divider,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(start = 72.dp, end = 16.dp),
                    )
                }
            }
        }
    }
}

/** Batch action bar for multi-select triage (screen 13). */
@Composable
fun MultiSelectBar(
    count: Int,
    onArchive: () -> Unit,
    onFlag: () -> Unit,
    onMove: () -> Unit,
    onMarkRead: () -> Unit,
    onTrash: () -> Unit,
    onExit: () -> Unit,
) {
    val x = LocalDaklyExtraColors.current
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Icon(
                    IconsDakly.close,
                    contentDescription = "Exit selection",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable { onExit() }
                        .padding(8.dp),
                )
                Text(
                    "$count selected",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
            }
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            ) {
                BatchAction(IconsDakly.archive, "Archive", onArchive)
                BatchAction(IconsDakly.star, "Flag", onFlag)
                BatchAction(IconsDakly.move, "Move", onMove)
                BatchAction(IconsDakly.markRead, "Read", onMarkRead)
                BatchAction(IconsDakly.trash, "Trash", onTrash, destructive = true)
            }
        }
    }
}

@Composable
private fun BatchAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, destructive: Boolean = false) {
    val x = LocalDaklyExtraColors.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .minimumInteractiveComponentSizeDakly(),
    ) {
        Icon(icon, contentDescription = label, tint = if (destructive) x.error else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (destructive) x.error else x.textSecondary)
    }
}

private fun Modifier.minimumInteractiveComponentSizeDakly(): Modifier = this.then(
    Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
)
