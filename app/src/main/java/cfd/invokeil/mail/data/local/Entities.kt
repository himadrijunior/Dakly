package cfd.invokeil.mail.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room schema, JMAP-shaped (architecture plan §7). Room is the single source
 * of truth; the UI reads ONLY from here. JMAP ids are stable opaque strings
 * and are used as primary keys. Local-only bookkeeping columns are flagged
 * in KDoc. Bodies/attachments are lazy.
 */

@Entity(tableName = "accounts")
data class AccountEntity(
    /** Mailflare JMAP account id (from session). */
    @PrimaryKey val accountId: String,
    /** Normalized server base URL, e.g. https://mail.example.com */
    val serverUrl: String,
    val email: String,
    val displayName: String,
    /** DEVICE_KEY (jmap-scoped key), APP_PASSWORD (Basic auth) or IMPORTED_KEY. */
    val authKind: AuthKind,
    /** Alias under which the credential lives in SecretStore. */
    val keyAlias: String,
    val primaryAccount: Boolean = false,
    val needsReauth: Boolean = false,
    /** RFC 8621 session reports isReadOnly for zero-access (E2E) accounts. */
    val isReadOnly: Boolean = false,
    val capabilitiesJson: String = "{}",
    val createdAt: Long = System.currentTimeMillis(),
    val lastSyncAt: Long = 0,
    val firstSyncDone: Boolean = false,
    /** 7 / 30 days or -1 for All — the offline depth card chosen on screen 06. */
    val offlineDepthDays: Int = 30,
)

enum class AuthKind { DEVICE_KEY, APP_PASSWORD, IMPORTED_KEY }

@Entity(
    tableName = "mailboxes",
    indices = [Index("accountId"), Index("parentId")],
)
data class MailboxEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    val name: String,
    val parentId: String?,
    /** JMAP role: "inbox", "drafts", "sent", "archive", "junk", "trash", null = custom. */
    val role: String?,
    val sortOrder: Long = 0,
    val totalEmails: Long = 0,
    val unreadEmails: Long = 0,
    val isSubscribed: Boolean = true,
)

@Entity(
    tableName = "emails",
    indices = [
        Index("accountId"),
        Index("threadId"),
        Index("receivedAt"),
        Index("pendingSync"),
    ],
)
data class EmailEntity(
    /** Stable JMAP Email id. */
    @PrimaryKey val id: String,
    val accountId: String,
    val blobId: String?,
    val threadId: String,
    val subject: String,
    val preview: String,
    val receivedAt: Long,
    val sentAt: Long?,
    val size: Long = 0,
    val fromName: String?,
    val fromEmail: String?,
    val toDisplay: String?,
    val ccDisplay: String?,
    val seen: Boolean = false,
    val flagged: Boolean = false,
    val isDraft: Boolean = false,
    val answered: Boolean = false,
    /** Full keyword map JSON (e.g. {"$seen":true,"$flagged":true}) — keep server truth. */
    val keywordsJson: String = "{}",
    /** Raw mailboxIds JSON: {"<mailboxId>": true}. Membership xref maintained below. */
    val mailboxIdsJson: String = "{}",
    val hasAttachment: Boolean = false,
    /** Local pending-changes guard: >0 while a queued action touches this row. */
    val pendingSync: Int = 0,
    /** Server-state column mirrors used for conflict guards (plan §7.3). */
    val bodyText: String? = null,
    val bodyHtml: String? = null,
    val bodyFetched: Boolean = false,
    /** list-unsubscribe raw header value if fetched (mailto: or https: URL). */
    val unsubscribeLink: String? = null,
    val attachmentMetaJson: String? = null,
)

@Entity(tableName = "email_mailbox_xref", primaryKeys = ["emailId", "mailboxId"])
data class EmailMailboxXref(
    val emailId: String,
    val mailboxId: String,
)

@Entity(tableName = "threads")
data class ThreadEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    val emailIdsJson: String = "[]",
    val snippet: String = "",
    val unreadCount: Int = 0,
    val receivedAt: Long = 0,
)

@Entity(tableName = "identities")
data class IdentityEntity(
    @PrimaryKey val id: String,
    val accountId: String,
    val name: String?,
    val email: String,
    val textSignature: String?,
    val htmlSignature: String?,
    val mayDelete: Boolean = true,
    /** Local default for compose From selector (client-side preference). */
    val isDefault: Boolean = false,
)

/** Outbox: drafts + the resumable 3-step send pipeline + local drafts. */
@Entity(tableName = "outbox", indices = [Index("accountId"), Index("state")])
data class OutboxEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val accountId: String,
    val kind: OutboxKind = OutboxKind.SEND,
    /** Server draft id once Email/set created the draft (null until step done). */
    val draftEmailId: String? = null,
    /** Client draft id used as Email/set #create key (uuid). */
    val clientDraftId: String,
    val identityId: String?,
    val fromEmail: String,
    val fromName: String?,
    val toJson: String = "[]",
    val ccJson: String = "[]",
    val bccJson: String = "[]",
    val subject: String = "",
    val bodyText: String = "",
    val inReplyTo: String? = null,
    val referencesJson: String? = null,
    /** [{"localUri":"content://...","name":"file.pdf","size":123,"type":"application/pdf","blobId":null,"uploaded":false}] */
    val attachmentsJson: String = "[]",
    val sendStep: SendStep = SendStep.UPLOAD_ATTACHMENTS,
    val state: OutboxState = OutboxState.PENDING,
    val attempts: Int = 0,
    val lastError: String? = null,
    /** Holds SUBMIT for the undo-send window (epoch millis). */
    val undoDeadline: Long = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

enum class OutboxKind { SEND, LOCAL_DRAFT, SERVER_DRAFT_EDIT }
enum class SendStep { UPLOAD_ATTACHMENTS, CREATE_DRAFT, SUBMIT, DONE }
enum class OutboxState { PENDING, HOLD_UNDO, SENDING, FAILED, PARKED, DONE, CANCELLED }

/**
 * Pending-action queue: every mutation applies to Room AND enqueues here in a
 * single transaction; the queue replays before every sync; sync never
 * overwrites a queued row and never resurrects a locally destroyed one.
 */
@Entity(
    tableName = "pending_actions",
    indices = [Index("accountId"), Index("coalesceKey", unique = true)],
)
data class PendingActionEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val accountId: String,
    /** MARK_SEEN, MARK_UNREAD, SET_FLAG, CLEAR_FLAG, MOVE, DESTROY, MAILBOX_CREATE, MAILBOX_RENAME. */
    val type: ActionType,
    val emailId: String?,
    val mailboxId: String?,
    /** JSON payload per type (e.g. target mailbox for MOVE). */
    val payloadJson: String = "{}",
    /** Coalescing key: same key = same logical action; newer replaces older. */
    val coalesceKey: String,
    val createdAt: Long = System.currentTimeMillis(),
)

enum class ActionType {
    MARK_SEEN, MARK_UNREAD, SET_FLAG, CLEAR_FLAG, MOVE, DESTROY,
    MAILBOX_CREATE, MAILBOX_RENAME, MARK_READ_WRITE
}

@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val accountId: String,
    /** Mutable in-memory state, persisted via upsert after each sync round. */
    var emailState: String? = null,
    var mailboxState: String? = null,
    var threadState: String? = null,
    var identityState: String? = null,
    var mailboxesSynced: Boolean = false,
    var identitiesSynced: Boolean = false,
    /** Cached session info (apiUrl, uploadUrl, downloadUrl, eventSourceUrl as JSON). */
    var sessionJson: String? = null,
)

/** FTS4 content index over emails for instant local search. */
@Entity(tableName = "emails_fts")
@androidx.room.Fts4
data class EmailFtsEntity(
    val emailId: String,
    val subject: String?,
    val preview: String?,
    val bodyText: String?,
    val senderName: String?,
    val senderEmail: String?,
)
