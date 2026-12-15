package cfd.invokeil.mail.data.repository

import cfd.invokeil.mail.data.local.EmailDao
import cfd.invokeil.mail.data.local.MailboxDao
import cfd.invokeil.mail.data.local.MailboxEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Client-side mailbox selection state (per app process): which mailbox the
 * inbox is showing, plus small synchronous helpers used by UI.
 */
@Singleton
class MailboxData @Inject constructor(
    private val mailboxDao: MailboxDao,
    private val emailDao: EmailDao,
) {
    private val _currentMailboxId = MutableStateFlow<String?>(null)
    val currentMailboxId: StateFlow<String?> = _currentMailboxId.asStateFlow()

    private val _currentMailbox = MutableStateFlow<MailboxEntity?>(null)
    val currentMailbox: StateFlow<MailboxEntity?> = _currentMailbox.asStateFlow()

    private var accountId: String? = null

    suspend fun setAccount(accountId: String) {
        this.accountId = accountId
        if (_currentMailboxId.value == null) {
            roleMailbox(accountId, "inbox")?.let { selectMailbox(it) }
        }
    }

    suspend fun selectMailbox(mb: MailboxEntity) {
        accountId = mb.accountId
        _currentMailboxId.value = mb.id
        _currentMailbox.value = mb
    }

    suspend fun roleMailbox(accountId: String, role: String): MailboxEntity? =
        mailboxDao.byRole(accountId, role)

    /** (role mailboxes, custom folders) for the drawer (screen 08). */
    suspend fun mailboxesFor(accountId: String): Pair<List<MailboxEntity>, List<MailboxEntity>> {
        val all = mailboxDao.forAccount(accountId)
        val roles = all.filter { it.role != null }.sortedBy { roleOrder(it.role) }
        val custom = all.filter { it.role == null }.sortedBy { it.name.lowercase() }
        return roles to custom
    }

    suspend fun unreadInMailbox(accountId: String): Int {
        val inbox = mailboxDao.byRole(accountId, "inbox") ?: return 0
        val rows = emailDao.observeMailbox(inbox.id).first()
        return rows.count { !it.seen }
    }

    fun titleFor(mb: MailboxEntity): String = when (mb.role) {
        "inbox" -> "Primary"
        "archive" -> "Archive"
        "drafts" -> "Drafts"
        "sent" -> "Sent"
        "junk" -> "Junk"
        "trash" -> "Trash"
        else -> mb.name.ifBlank { "Mail" }
    }

    private fun roleOrder(role: String?): Int = when (role) {
        "inbox" -> 0
        "drafts" -> 1
        "sent" -> 2
        "archive" -> 3
        "junk" -> 4
        "trash" -> 5
        else -> 6
    }
}
