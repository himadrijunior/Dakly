package cfd.invokeil.mail.feature.inbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import cfd.invokeil.mail.core.datastore.AppearanceRepository
import cfd.invokeil.mail.core.datastore.GeneralSettingsRepository
import cfd.invokeil.mail.data.local.AccountEntity
import cfd.invokeil.mail.data.local.EmailEntity
import cfd.invokeil.mail.data.local.MailboxEntity
import cfd.invokeil.mail.data.repository.AccountRepository
import cfd.invokeil.mail.data.repository.EmailRepository
import cfd.invokeil.mail.data.repository.MailboxData
import cfd.invokeil.mail.data.repository.OutboxRepository
import cfd.invokeil.mail.data.repository.SmartActions
import cfd.invokeil.mail.data.repository.SyncRepository
import cfd.invokeil.mail.work.SyncScheduler
import cfd.invokeil.mail.core.common.TimeFormat
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Inbox state (screens 07/08/13/37): paged mailbox rows from Room ONLY,
 * bundle cards for unread folders, multi-select triage, swipe config from
 * appearance, undo, banners (offline/re-auth), mailbox switch.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class InboxViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val emailRepository: EmailRepository,
    private val syncRepository: SyncRepository,
    private val mailboxData: MailboxData,
    private val outboxRepository: OutboxRepository,
    val appearanceRepository: AppearanceRepository,
    private val generalSettings: GeneralSettingsRepository,
    private val syncScheduler: SyncScheduler,
) : ViewModel() {

    data class UiState(
        val account: AccountEntity? = null,
        val accounts: List<AccountEntity> = emptyList(),
        val currentMailbox: MailboxEntity? = null,
        val roleMailboxes: List<MailboxEntity> = emptyList(),
        val customFolders: List<MailboxEntity> = emptyList(),
        val bundles: List<MailboxEntity> = emptyList(),
        val title: String = "Primary",
        val unreadTotal: Int = 0,
        val selectionMode: Boolean = false,
        val selectedIds: Set<String> = emptySet(),
        val syncing: Boolean = false,
        val showDrawer: Boolean = false,
        val showCustomize: Boolean = false,
        val snackbar: String? = null,
        val snackbarAction: (() -> Unit)? = null,
        val offlineBanner: Boolean = false,
        val reAuthBanner: Boolean = false,
        val empty: Boolean = false,
        val loaded: Boolean = false,
    )

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    /** Paged rows for the current mailbox (Room only; stable JMAP-id keys). */
    val pager: Flow<PagingData<EmailEntity>> = mailboxData.currentMailboxId
        .flatMapLatest { mbId ->
            if (mbId == null) flowOf(PagingData.empty())
            else emailRepository.inboxPager(mbId)
        }
        .cachedIn(viewModelScope)

    val appearance = appearanceRepository.settings

    init {
        viewModelScope.launch {
            accountRepository.observeAccounts().collectLatest { accounts ->
                val account = accounts.firstOrNull { !it.needsReauth } ?: accounts.firstOrNull()
                val accountId = account?.accountId
                _ui.update {
                    it.copy(
                        accounts = accounts,
                        account = account,
                        reAuthBanner = accounts.any { acc -> acc.needsReauth },
                    )
                }
                if (accountId != null) {
                    mailboxData.setAccount(accountId)
                    syncScheduler.syncNow(accountId)
                    syncRepository.syncNow(accountId).onSuccess {
                        refreshMailboxes(accountId)
                    }
                } else {
                    _ui.update { it.copy(loaded = true, empty = true) }
                }
            }
        }
        viewModelScope.launch {
            mailboxData.currentMailbox.collectLatest { mb ->
                _ui.update { s -> s.copy(currentMailbox = mb) }
                mb?.let {
                    val acc = _ui.value.account ?: return@collectLatest
                    refreshMailboxes(acc.accountId)
                }
            }
        }
        viewModelScope.launch {
            combine(
                mailboxData.currentMailboxId,
                _ui.map { it.account?.accountId }.distinctUntilChanged(),
            ) { mbId, accId -> mbId to accId }
                .collectLatest { (_, accId) ->
                    if (accId != null) {
                        val unread = mailboxData.unreadInMailbox(accId)
                        _ui.update { it.copy(unreadTotal = unread) }
                    }
                }
        }
    }

    private suspend fun refreshMailboxes(accountId: String) {
        val (role, custom) = mailboxData.mailboxesFor(accountId)
        val inbox = mailboxData.roleMailbox(accountId, "inbox")
        val bundles = custom.filter { it.unreadEmails > 0 }.take(3)
        val current = _ui.value.currentMailbox ?: inbox
        _ui.update {
            it.copy(
                roleMailboxes = role,
                customFolders = custom,
                bundles = bundles,
                currentMailbox = current,
                title = current?.let { mb -> mailboxData.titleFor(mb) } ?: "Primary",
                loaded = true,
                empty = role.isEmpty(),
            )
        }
        if (current != null) mailboxData.selectMailbox(current)
    }

    // ------------------------------------------------------------- actions

    fun refresh() {
        val acc = _ui.value.account ?: return
        _ui.update { it.copy(syncing = true) }
        viewModelScope.launch {
            syncRepository.syncNow(acc.accountId).onSuccess { refreshMailboxes(acc.accountId) }
            _ui.update { it.copy(syncing = false) }
        }
    }

    fun selectMailbox(mb: MailboxEntity) {
        viewModelScope.launch { mailboxData.selectMailbox(mb) }
        _ui.update { it.copy(showDrawer = false, title = mailboxData.titleFor(mb), selectionMode = false, selectedIds = emptySet()) }
    }

    fun openDrawer(open: Boolean = true) {
        _ui.update { it.copy(showDrawer = open) }
    }

    fun openCustomize(open: Boolean = true) {
        _ui.update { it.copy(showCustomize = open) }
    }

    fun toggleSelection(emailId: String) {
        _ui.update {
            val ids = it.selectedIds.toMutableSet()
            if (ids.contains(emailId)) ids.remove(emailId) else ids.add(emailId)
            it.copy(selectionMode = ids.isNotEmpty() || it.selectionMode, selectedIds = ids)
        }
    }

    fun beginSelection(emailId: String) {
        _ui.update { it.copy(selectionMode = true, selectedIds = setOf(emailId)) }
    }

    fun selectAllVisible(allIds: List<String>) {
        _ui.update { it.copy(selectedIds = allIds.toSet()) }
    }

    fun exitSelection() {
        _ui.update { it.copy(selectionMode = false, selectedIds = emptySet()) }
    }

    private fun actionWithUndo(message: String, undo: (() -> Unit)?) {
        _ui.update { it.copy(snackbar = message, snackbarAction = undo) }
    }

    fun onRowSwipe(emailId: String, action: cfd.invokeil.mail.core.datastore.SwipeAction) {
        val acc = _ui.value.account?.accountId ?: return
        when (action) {
            cfd.invokeil.mail.core.datastore.SwipeAction.ARCHIVE -> {
                viewModelScope.launch {
                    val original = emailRepository.currentMailboxOf(emailId)
                    emailRepository.archive(acc, emailId)
                    actionWithUndo("Archived · Undo") {
                        viewModelScope.launch {
                            val archiveId = mailboxData.roleMailbox(acc, "archive")?.id
                            if (original != null && original != archiveId) emailRepository.undoMove(acc, emailId, original)
                        }
                    }
                }
            }
            cfd.invokeil.mail.core.datastore.SwipeAction.TRASH -> {
                viewModelScope.launch {
                    val original = emailRepository.currentMailboxOf(emailId)
                    emailRepository.trash(acc, emailId)
                    actionWithUndo("Trashed · Undo") {
                        viewModelScope.launch {
                            val trashId = mailboxData.roleMailbox(acc, "trash")?.id
                            if (original != null && original != trashId) emailRepository.undoMove(acc, emailId, original)
                        }
                    }
                }
            }
            cfd.invokeil.mail.core.datastore.SwipeAction.FLAG -> {
                viewModelScope.launch {
                    emailRepository.setFlagged(acc, emailId, true)
                    actionWithUndo("Flagged · Undo") {
                        viewModelScope.launch { emailRepository.setFlagged(acc, emailId, false) }
                    }
                }
            }
            cfd.invokeil.mail.core.datastore.SwipeAction.READ -> {
                viewModelScope.launch {
                    emailRepository.setSeen(acc, emailId, true)
                    actionWithUndo("Marked read · Undo") {
                        viewModelScope.launch { emailRepository.setSeen(acc, emailId, false) }
                    }
                }
            }
            cfd.invokeil.mail.core.datastore.SwipeAction.MOVE -> {
                cfd.invokeil.mail.ui.navigation.UiBus.requestMove(acc, listOf(emailId))
            }
            cfd.invokeil.mail.core.datastore.SwipeAction.NONE -> Unit
        }
    }

    fun starToggle(emailId: String) {
        val acc = _ui.value.account?.accountId ?: return
        viewModelScope.launch {
            val email = emailRepository.email(emailId) ?: return@launch
            emailRepository.setFlagged(acc, emailId, !email.flagged)
        }
    }

    fun smartAction(emailId: String, pill: SmartActions.Pill) {
        val acc = _ui.value.account?.accountId ?: return
        if (pill is SmartActions.Pill.CopyCode) {
            _ui.update { it.copy(snackbar = "Code copied", snackbarAction = null) }
            // clipboard write happens in the screen (needs ClipboardManager)
        }
    }

    // Batch actions (13)
    fun batchArchive() = batchMoveTo("archive", "Archived")
    fun batchTrash() = batchMoveTo("trash", "Trashed")

    private fun batchMoveTo(role: String, verb: String) {
        val acc = _ui.value.account?.accountId ?: return
        val ids = _ui.value.selectedIds.toList()
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val target = mailboxData.roleMailbox(acc, role) ?: return@launch
            val originals = ids.map { emailRepository.currentMailboxOf(it) }.zip(ids).toMap()
            emailRepository.batchMove(acc, ids, target.id)
            _ui.update { it.copy(selectionMode = false, selectedIds = emptySet()) }
            actionWithUndo("$verb ${ids.size} · Undo") {
                viewModelScope.launch {
                    ids.forEach { id ->
                        val original = originals[id]
                        val trashId = mailboxData.roleMailbox(acc, role)?.id
                        if (original != null && original != trashId) emailRepository.undoMove(acc, id, original)
                    }
                }
            }
        }
    }

    fun batchFlag() {
        val acc = _ui.value.account?.accountId ?: return
        val ids = _ui.value.selectedIds.toList()
        viewModelScope.launch {
            emailRepository.batchFlag(acc, ids, true)
            _ui.update { it.copy(selectionMode = false, selectedIds = emptySet()) }
            actionWithUndo("Flagged ${ids.size} · Undo") {
                viewModelScope.launch { emailRepository.batchFlag(acc, ids, false) }
            }
        }
    }

    fun batchMarkRead() {
        val acc = _ui.value.account?.accountId ?: return
        val ids = _ui.value.selectedIds.toList()
        viewModelScope.launch {
            emailRepository.batchSeen(acc, ids, true)
            _ui.update { it.copy(selectionMode = false, selectedIds = emptySet()) }
            actionWithUnlock("Marked ${ids.size} read · Undo") {
                viewModelScope.launch { emailRepository.batchSeen(acc, ids, false) }
            }
        }
    }

    private fun actionWithUnlock(message: String, undo: (() -> Unit)?) {
        actionWithUndo(message, undo)
    }

    fun batchMove() {
        val acc = _ui.value.account?.accountId ?: return
        val ids = _ui.value.selectedIds.toList()
        _ui.update { it.copy(selectionMode = false, selectedIds = emptySet()) }
        cfd.invokeil.mail.ui.navigation.UiBus.requestMove(acc, ids)
    }

    fun dismissSnackbar() {
        _ui.update { it.copy(snackbar = null, snackbarAction = null) }
    }

    fun goReAuth(nav: () -> Unit) { nav() }
}
