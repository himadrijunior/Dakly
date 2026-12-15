package cfd.invokeil.mail.data.repository

import cfd.invokeil.mail.core.common.AppError
import cfd.invokeil.mail.data.local.AccountDao
import cfd.invokeil.mail.data.local.ActionType
import cfd.invokeil.mail.data.local.EmailDao
import cfd.invokeil.mail.data.local.EmailEntity
import cfd.invokeil.mail.data.local.MailboxDao
import cfd.invokeil.mail.data.local.PendingActionDao
import cfd.invokeil.mail.data.local.PendingActionEntity
import androidx.paging.Pager
import androidx.paging.PagingConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import cfd.invokeil.mail.core.network.Http
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Optimistic writes + pending-action queue. Every mutation applies to Room AND
 * enqueues a server action in ONE logical unit; coalescing = same key, newest
 * intent wins; the UI never waits on the network (golden rule 6).
 */
@Singleton
class EmailRepository @Inject constructor(
    private val accountDao: AccountDao,
    private val emailDao: EmailDao,
    private val mailboxDao: MailboxDao,
    private val pendingActionDao: PendingActionDao,
) {
    private val json: Json = Http.json

    // ---------------------------------------------------------------- reads

    fun inboxPager(mailboxId: String) = Pager(PagingConfig(pageSize = 50, enablePlaceholders = false)) {
        emailDao.pagingForMailbox(mailboxId)
    }.flow

    fun observeMailbox(mailboxId: String): Flow<List<EmailEntity>> = emailDao.observeMailbox(mailboxId)

    fun observeEmail(id: String): Flow<EmailEntity?> = emailDao.observe(id)

    suspend fun email(id: String): EmailEntity? = emailDao.get(id)

    fun observeThread(threadId: String): Flow<List<EmailEntity>> = emailDao.observeThread(threadId)

    fun pendingCount(accountId: String): Flow<Int> = pendingActionDao.observeCount(accountId)

    // ------------------------------------------------------------- writes

    /** Mark seen/unread optimistically; enqueues $seen change. */
    suspend fun setSeen(accountId: String, emailId: String, seen: Boolean) {
        emailDao.setSeen(emailId, seen, guardDelta = 1)
        enqueue(
            accountId, emailId,
            if (seen) ActionType.MARK_SEEN else ActionType.MARK_UNREAD,
            coalesceKey = "seen:$emailId",
            payload = mapOf("seen" to seen.toString()),
        )
    }

    suspend fun setFlagged(accountId: String, emailId: String, flagged: Boolean) {
        emailDao.setFlagged(emailId, flagged, guardDelta = 1)
        enqueue(
            accountId, emailId,
            if (flagged) ActionType.SET_FLAG else ActionType.CLEAR_FLAG,
            coalesceKey = "flag:$emailId",
            payload = mapOf("flagged" to flagged.toString()),
        )
    }

    /** Move: rewrites mailboxIds locally (single folder semantics) + queues. */
    suspend fun move(accountId: String, emailId: String, targetMailboxId: String) {
        val email = emailDao.get(emailId) ?: return
        val updated = email.copy(mailboxIdsJson = json.encodeToString(
            MapSerializer(String.serializer(), Boolean.serializer()), mapOf(targetMailboxId to true)))
        emailDao.insertEmailWithMeta(updated, listOf(targetMailboxId))
        enqueue(
            accountId, emailId, ActionType.MOVE,
            coalesceKey = "move:$emailId",
            mailboxId = targetMailboxId,
            payload = mapOf("to" to targetMailboxId),
        )
        touchMailboxCounts(listOf(email))
    }

    /** Archive = move to archive mailbox. */
    suspend fun archive(accountId: String, emailId: String) {
        val archive = mailboxDao.byRole(accountId, "archive") ?: return
        move(accountId, emailId, archive.id)
    }

    /** Trash = move to trash mailbox (undo-able). */
    suspend fun trash(accountId: String, emailId: String) {
        val trash = mailboxDao.byRole(accountId, "trash") ?: return
        move(accountId, emailId, trash.id)
    }

    /** Local destroy (permanent): removes row + queues Email/set destroy. */
    suspend fun destroy(accountId: String, emailId: String) {
        emailDao.deleteEmailCascade(emailId)
        enqueue(accountId, emailId, ActionType.DESTROY, coalesceKey = "destroy:$emailId")
    }

    /** Undo for moves: restores previous mailbox and CANCELS the queued action (flow 2). */
    suspend fun undoMove(accountId: String, emailId: String, originalMailboxId: String) {
        val action = pendingActionDao.byKey("move:$emailId")
        if (action != null) pendingActionDao.deleteAll(listOf(action.rowId))
        val email = emailDao.get(emailId) ?: return
        val restored = email.copy(
            mailboxIdsJson = json.encodeToString(
                MapSerializer(String.serializer(), Boolean.serializer()), mapOf(originalMailboxId to true)),
        )
        emailDao.insertEmailWithMeta(restored, listOf(originalMailboxId))
        emailDao.adjustPendingSync(emailId, -1)
    }

    /**
     * Undo for seen/flag/trash-reversal: applies the inverse locally and
     * coalesces the queue to the newest intent (queue replay-first semantics).
     */
    suspend fun undoKeyword(accountId: String, emailId: String, inverseType: ActionType) {
        when (inverseType) {
            ActionType.MARK_SEEN -> { emailDao.setSeen(emailId, true, 1); enqueue(accountId, emailId, ActionType.MARK_SEEN, "seen:$emailId", mapOf("seen" to "true")) }
            ActionType.MARK_UNREAD -> { emailDao.setSeen(emailId, false, 1); enqueue(accountId, emailId, ActionType.MARK_UNREAD, "seen:$emailId", mapOf("seen" to "false")) }
            ActionType.SET_FLAG -> { emailDao.setFlagged(emailId, true, 1); enqueue(accountId, emailId, ActionType.SET_FLAG, "flag:$emailId", mapOf("flagged" to "true")) }
            ActionType.CLEAR_FLAG -> { emailDao.setFlagged(emailId, false, 1); enqueue(accountId, emailId, ActionType.CLEAR_FLAG, "flag:$emailId", mapOf("flagged" to "false")) }
            else -> Unit
        }
    }

    /** Batch variants for multi-select triage (screen 13). */
    suspend fun batchSeen(accountId: String, emailIds: List<String>, seen: Boolean) {
        emailDao.markSeenAll(emailIds)
        emailIds.forEach { setSeen(accountId, it, seen) }
    }

    suspend fun batchMove(accountId: String, emailIds: List<String>, targetMailboxId: String) {
        emailIds.forEach { move(accountId, it, targetMailboxId) }
    }

    suspend fun batchFlag(accountId: String, emailIds: List<String>, flagged: Boolean) {
        emailIds.forEach { setFlagged(accountId, it, flagged) }
    }

    suspend fun batchTrash(accountId: String, emailIds: List<String>) {
        val trash = mailboxDao.byRole(accountId, "trash") ?: return
        batchMove(accountId, emailIds, trash.id)
    }

    /** The pre-action mailbox for undo (reads Room BEFORE change). */
    suspend fun currentMailboxOf(emailId: String): String? {
        val email = emailDao.get(emailId) ?: return null
        return cfd.invokeil.mail.data.local.mailboxIdsOf(email).firstOrNull()
    }

    // ---------------------------------------------------------- folder mgmt

    /** Creates a local mailbox row (temp negative id) + queues Mailbox/set create. */
    suspend fun createFolder(accountId: String, name: String): Boolean {
        if (name.isBlank()) return false
        val existing = mailboxDao.forAccount(accountId)
        if (existing.any { it.name.equals(name, ignoreCase = true) }) {
            throw AppError.Validation("A folder named \"$name\" already exists.")
        }
        val tempId = "local-${System.currentTimeMillis()}"
        mailboxDao.upsertAll(listOf(
            cfd.invokeil.mail.data.local.MailboxEntity(
                id = tempId, accountId = accountId, name = name, parentId = null, role = null,
            )
        ))
        enqueue(
            accountId, null, ActionType.MAILBOX_CREATE,
            coalesceKey = "mbcreate:${name.lowercase()}",
            payload = mapOf("name" to name, "tempId" to tempId),
        )
        return true
    }

    suspend fun renameFolder(accountId: String, mailboxId: String, newName: String) {
        val mb = mailboxDao.get(mailboxId) ?: return
        mailboxDao.upsertAll(listOf(mb.copy(name = newName)))
        enqueue(
            accountId, null, ActionType.MAILBOX_RENAME,
            coalesceKey = "mbrename:$mailboxId",
            mailboxId = mailboxId,
            payload = mapOf("name" to newName),
        )
    }

    // -------------------------------------------------------------- internals

    private suspend fun enqueue(
        accountId: String,
        emailId: String?,
        type: ActionType,
        coalesceKey: String,
        payload: Map<String, String> = emptyMap(),
        mailboxId: String? = null,
    ) {
        val payloadJson = json.encodeToString(MapSerializer(String.serializer(), String.serializer()), payload)
        val existing = pendingActionDao.byKey(coalesceKey)
        val row = PendingActionEntity(
            rowId = existing?.rowId ?: 0,
            accountId = accountId,
            type = type,
            emailId = emailId,
            mailboxId = mailboxId ?: existing?.mailboxId,
            payloadJson = payloadJson,
            coalesceKey = coalesceKey,
            createdAt = System.currentTimeMillis(),
        )
        pendingActionDao.insert(row)
    }

    private suspend fun touchMailboxCounts(emails: List<EmailEntity>) {
        // counts come from server on next Mailbox/changes; local move affects
        // unread for drawer immediately
        emails.forEach { e ->
            cfd.invokeil.mail.data.local.mailboxIdsOf(e).forEach { mbId ->
                val mb = mailboxDao.get(mbId) ?: return@forEach
                mailboxDao.upsertAll(listOf(mb))
            }
        }
    }
}
