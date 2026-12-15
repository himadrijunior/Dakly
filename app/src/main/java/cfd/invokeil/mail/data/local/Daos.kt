package cfd.invokeil.mail.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import androidx.paging.PagingSource

@Dao
interface AccountDao {
    @Query("SELECT * FROM accounts ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM accounts ORDER BY createdAt ASC")
    suspend fun getAll(): List<AccountEntity>

    @Query("SELECT * FROM accounts WHERE accountId = :id")
    suspend fun get(id: String): AccountEntity?

    @Query("SELECT * FROM accounts WHERE accountId = :id")
    fun observe(id: String): Flow<AccountEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(account: AccountEntity)

    @Query("DELETE FROM accounts WHERE accountId = :id")
    suspend fun delete(id: String)

    @Query("SELECT COUNT(*) FROM accounts")
    suspend fun count(): Int

    @Query("UPDATE accounts SET needsReauth = :needs WHERE accountId = :id")
    suspend fun setNeedsReauth(id: String, needs: Boolean)

    @Query("UPDATE accounts SET lastSyncAt = :at, firstSyncDone = 1, offlineDepthDays = :depthDays WHERE accountId = :id")
    suspend fun markSynced(id: String, at: Long, depthDays: Int)
}

@Dao
interface MailboxDao {
    @Query("SELECT * FROM mailboxes WHERE accountId = :accountId ORDER BY sortOrder ASC")
    fun observeForAccount(accountId: String): Flow<List<MailboxEntity>>

    @Query("SELECT * FROM mailboxes WHERE accountId = :accountId ORDER BY sortOrder ASC")
    suspend fun forAccount(accountId: String): List<MailboxEntity>

    @Query("SELECT * FROM mailboxes WHERE accountId = :accountId AND role = :role LIMIT 1")
    suspend fun byRole(accountId: String, role: String): MailboxEntity?

    @Query("SELECT * FROM mailboxes WHERE id = :id")
    suspend fun get(id: String): MailboxEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(mailboxes: List<MailboxEntity>)

    @Query("DELETE FROM mailboxes WHERE accountId = :accountId AND id NOT IN (:keepIds)")
    suspend fun deleteAbsent(accountId: String, keepIds: List<String>)

    @Query("DELETE FROM mailboxes WHERE accountId = :accountId")
    suspend fun deleteAllFor(accountId: String)
}

@Dao
interface EmailDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(emails: List<EmailEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(email: EmailEntity)

    @Query("SELECT * FROM emails WHERE id = :id")
    suspend fun get(id: String): EmailEntity?

    @Query("SELECT * FROM emails WHERE id = :id")
    fun observe(id: String): Flow<EmailEntity?>

    @Query("DELETE FROM emails WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM emails WHERE accountId = :accountId")
    suspend fun deleteAllFor(accountId: String)

    /** Inbox-style listing paged by Room+Paging 3 (stable keys = JMAP email id). */
    @Query("""
        SELECT e.* FROM emails e
        JOIN email_mailbox_xref x ON e.id = x.emailId
        WHERE x.mailboxId = :mailboxId
        ORDER BY e.receivedAt DESC
    """)
    fun pagingForMailbox(mailboxId: String): PagingSource<Int, EmailEntity>

    @Query("""
        SELECT e.* FROM emails e
        JOIN email_mailbox_xref x ON e.id = x.emailId
        WHERE x.mailboxId = :mailboxId
        ORDER BY e.receivedAt DESC
    """)
    fun observeMailbox(mailboxId: String): Flow<List<EmailEntity>>

    @Query("""
        SELECT e.* FROM emails e
        JOIN email_mailbox_xref x ON e.id = x.emailId
        WHERE x.mailboxId IN (:mailboxIds)
        ORDER BY e.receivedAt DESC
        LIMIT :limit
    """)
    suspend fun latestInMailboxes(mailboxIds: List<String>, limit: Int): List<EmailEntity>

    @Query("SELECT * FROM emails WHERE threadId = :threadId ORDER BY receivedAt ASC")
    fun observeThread(threadId: String): Flow<List<EmailEntity>>

    @Query("SELECT * FROM emails WHERE accountId = :accountId AND id NOT IN (:keepIds) AND pendingSync = 0 AND receivedAt < :cutoff")
    suspend fun staleBeyondWindow(accountId: String, keepIds: List<String>, cutoff: Long): List<EmailEntity>

    @Query("UPDATE emails SET seen = :seen, pendingSync = pendingSync + :guardDelta WHERE id = :id")
    suspend fun setSeen(id: String, seen: Boolean, guardDelta: Int)

    @Query("UPDATE emails SET flagged = :flagged, pendingSync = pendingSync + :guardDelta WHERE id = :id")
    suspend fun setFlagged(id: String, flagged: Boolean, guardDelta: Int)

    @Query("UPDATE emails SET pendingSync = pendingSync + :delta WHERE id = :id")
    suspend fun adjustPendingSync(id: String, delta: Int)

    @Query("UPDATE emails SET seen = 1, pendingSync = pendingSync + 1 WHERE id IN (:ids)")
    suspend fun markSeenAll(ids: List<String>)

    @Query("SELECT COUNT(*) FROM emails WHERE accountId = :accountId")
    suspend fun countForAccount(accountId: String): Int

    @Query("SELECT COUNT(*) FROM emails e JOIN email_mailbox_xref x ON e.id = x.emailId WHERE x.mailboxId = :mailboxId")
    suspend fun countInMailbox(mailboxId: String): Int

    @Query("""
        SELECT e.* FROM emails e JOIN email_mailbox_xref x ON e.id = x.emailId
        WHERE x.mailboxId = :mailboxId AND e.bodyFetched = 0 AND e.isDraft = 0
        ORDER BY e.receivedAt DESC LIMIT :limit
    """)
    suspend fun bodiesToPrefetch(mailboxId: String, limit: Int): List<EmailEntity>

    @Query("UPDATE emails SET bodyText = NULL, bodyHtml = NULL, bodyFetched = 0 WHERE accountId = :accountId AND isDraft = 0 AND receivedAt < :cutoff")
    suspend fun pruneBodiesOlderThan(accountId: String, cutoff: Long): Int

    /** Local FTS search (FTS4 MATCH). */
    @Query("""
        SELECT emailId FROM emails_fts
        WHERE emails_fts MATCH :ftsQuery
        ORDER BY rowid DESC
        LIMIT :limit
    """)
    suspend fun ftsSearch(ftsQuery: String, limit: Int): List<String>

    @Query("SELECT * FROM emails WHERE id IN (:ids) ORDER BY receivedAt DESC")
    suspend fun byIds(ids: List<String>): List<EmailEntity>

    @Query("SELECT * FROM emails WHERE accountId = :accountId ORDER BY receivedAt DESC LIMIT :limit")
    suspend fun newestForAccount(accountId: String, limit: Int): List<EmailEntity>

    // ---------- write transaction helpers (email + xref + fts stay in sync) ----------
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertXrefs(xrefs: List<EmailMailboxXref>)

    @Query("DELETE FROM email_mailbox_xref WHERE emailId = :emailId")
    suspend fun clearXrefs(emailId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFts(fts: EmailFtsEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFtsAll(fts: List<EmailFtsEntity>)

    @Query("DELETE FROM emails_fts WHERE emailId = :emailId")
    suspend fun deleteFts(emailId: String)

    @Query("DELETE FROM emails_fts WHERE emailId IN (:emailIds)")
    suspend fun deleteFtsAll(emailIds: List<String>)

    @Transaction
    suspend fun insertEmailWithMeta(email: EmailEntity, mailboxIds: List<String>) {
        upsert(email)
        clearXrefs(email.id)
        insertXrefs(mailboxIds.map { EmailMailboxXref(email.id, it) })
        upsertFts(ftsOf(email))
    }

    @Transaction
    suspend fun insertEmailsWithMeta(emails: List<EmailEntity>) {
        emails.forEach { e ->
            upsert(e)
            clearXrefs(e.id)
            insertXrefs(mailboxIdsOf(e).map { EmailMailboxXref(e.id, it) })
            upsertFts(ftsOf(e))
        }
    }

    @Transaction
    suspend fun deleteEmailCascade(emailId: String) {
        delete(emailId)
        clearXrefs(emailId)
        deleteFts(emailId)
    }

    @Transaction
    suspend fun deleteEmailsCascade(emailIds: List<String>) {
        emailIds.forEach { deleteEmailCascade(it) }
    }
}

/** JSON helpers used by the DAO transaction implementations above. */
fun ftsOf(e: EmailEntity) = EmailFtsEntity(
    emailId = e.id,
    subject = e.subject,
    preview = e.preview,
    bodyText = e.bodyText,
    senderName = e.fromName,
    senderEmail = e.fromEmail,
)

fun mailboxIdsOf(e: EmailEntity): List<String> {
    if (e.mailboxIdsJson.isBlank() || e.mailboxIdsJson == "{}") return emptyList()
    return Regex("\"([^\"]+)\"\\s*:\\s*true").findAll(e.mailboxIdsJson).map { it.groupValues[1] }.toList()
}

@Dao
interface ThreadDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(threads: List<ThreadEntity>)

    @Query("SELECT * FROM threads WHERE id = :id")
    suspend fun get(id: String): ThreadEntity?

    @Query("DELETE FROM threads WHERE accountId = :accountId")
    suspend fun deleteAllFor(accountId: String)
}

@Dao
interface IdentityDao {
    @Query("SELECT * FROM identities WHERE accountId = :accountId")
    fun observeForAccount(accountId: String): Flow<List<IdentityEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(list: List<IdentityEntity>)

    @Query("DELETE FROM identities WHERE accountId = :accountId AND id NOT IN (:keepIds)")
    suspend fun deleteAbsent(accountId: String, keepIds: List<String>)

    @Query("DELETE FROM identities WHERE accountId = :accountId")
    suspend fun deleteAllFor(accountId: String)

    // accountId scoped: Room rejects unused query params, and resetting isDefault
    // must not wipe the default of OTHER accounts (was a real cross-account bug).
    @Query("UPDATE identities SET isDefault = (id = :id) WHERE accountId = :accountId")
    suspend fun setDefault(accountId: String, id: String)

    @Query("SELECT * FROM identities WHERE accountId = :accountId ORDER BY isDefault DESC, email ASC")
    suspend fun forAccount(accountId: String): List<IdentityEntity>

    @Query("SELECT * FROM identities WHERE id = :id")
    suspend fun get(id: String): IdentityEntity?

    @Query("UPDATE identities SET name = :name, textSignature = :textSignature WHERE id = :id")
    suspend fun updateLocal(id: String, name: String?, textSignature: String?)
}

@Dao
interface OutboxDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: OutboxEntity): Long

    @Update
    suspend fun update(item: OutboxEntity)

    @Query("SELECT * FROM outbox WHERE rowId = :rowId")
    suspend fun get(rowId: Long): OutboxEntity?

    @Query("SELECT * FROM outbox WHERE accountId = :accountId AND state IN ('PENDING','HOLD_UNDO','SENDING','FAILED','PARKED') ORDER BY createdAt DESC")
    fun observeActive(accountId: String): Flow<List<OutboxEntity>>

    @Query("SELECT * FROM outbox WHERE accountId = :accountId AND state IN ('PENDING','HOLD_UNDO','SENDING') ORDER BY createdAt ASC")
    suspend fun inFlight(accountId: String): List<OutboxEntity>

    @Query("SELECT * FROM outbox WHERE state = 'PENDING' OR state = 'HOLD_UNDO' ORDER BY createdAt ASC")
    suspend fun allPending(): List<OutboxEntity>

    @Query("SELECT * FROM outbox WHERE accountId = :accountId AND kind = 'LOCAL_DRAFT' AND state = 'PENDING' ORDER BY updatedAt DESC")
    fun observeLocalDrafts(accountId: String): Flow<List<OutboxEntity>>

    @Query("DELETE FROM outbox WHERE rowId = :rowId")
    suspend fun delete(rowId: Long)

    @Query("DELETE FROM outbox WHERE accountId = :accountId")
    suspend fun deleteAllFor(accountId: String)

    @Query("SELECT * FROM outbox WHERE clientDraftId = :clientDraftId AND state IN ('PENDING','HOLD_UNDO') LIMIT 1")
    suspend fun byClientDraftId(clientDraftId: String): OutboxEntity?

    @Query("UPDATE outbox SET state = :state, lastError = :error, updatedAt = :at, attempts = attempts + 1 WHERE rowId = :rowId")
    suspend fun mark(rowId: Long, state: OutboxState, error: String?, at: Long)
}

@Dao
interface PendingActionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(action: PendingActionEntity)

    @Query("SELECT * FROM pending_actions WHERE accountId = :accountId ORDER BY createdAt ASC")
    suspend fun queueFor(accountId: String): List<PendingActionEntity>

    @Query("SELECT COUNT(*) FROM pending_actions WHERE accountId = :accountId")
    fun observeCount(accountId: String): Flow<Int>

    @Query("DELETE FROM pending_actions WHERE rowId IN (:ids)")
    suspend fun deleteAll(ids: List<Long>)

    @Query("SELECT * FROM pending_actions WHERE coalesceKey = :key LIMIT 1")
    suspend fun byKey(key: String): PendingActionEntity?

    @Query("DELETE FROM pending_actions WHERE accountId = :accountId")
    suspend fun deleteAllFor(accountId: String)
}

@Dao
interface SyncStateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(state: SyncStateEntity)

    @Query("SELECT * FROM sync_state WHERE accountId = :accountId")
    suspend fun get(accountId: String): SyncStateEntity?

    @Query("SELECT * FROM sync_state WHERE accountId = :accountId")
    fun observe(accountId: String): Flow<SyncStateEntity?>

    @Query("DELETE FROM sync_state WHERE accountId = :accountId")
    suspend fun delete(accountId: String)
}
