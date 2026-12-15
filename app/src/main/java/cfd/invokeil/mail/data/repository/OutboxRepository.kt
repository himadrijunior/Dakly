package cfd.invokeil.mail.data.repository

import cfd.invokeil.mail.core.common.AppError
import cfd.invokeil.mail.core.common.normalize
import cfd.invokeil.mail.core.datastore.AppearanceRepository
import cfd.invokeil.mail.data.local.AccountDao
import cfd.invokeil.mail.data.local.IdentityDao
import cfd.invokeil.mail.data.local.MailboxDao
import cfd.invokeil.mail.data.local.OutboxDao
import cfd.invokeil.mail.data.local.OutboxEntity
import cfd.invokeil.mail.data.local.OutboxKind
import cfd.invokeil.mail.data.local.OutboxState
import cfd.invokeil.mail.data.local.SendStep
import cfd.invokeil.mail.data.mapper.AttachmentMeta
import cfd.invokeil.mail.data.mapper.AttachmentMetaList
import cfd.invokeil.mail.data.mapper.parseAttachmentMeta
import cfd.invokeil.mail.data.remote.jmap.JmapClient
import cfd.invokeil.mail.data.remote.jmap.JmapSession
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import cfd.invokeil.mail.core.network.Http
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Outbox pipeline (plan §8.2/flow 4): UPLOAD_ATTACHMENTS → CREATE_DRAFT →
 * SUBMIT, resumable after process death; 5-attempt cap then PARKED for manual
 * retry; undo-send holds SUBMIT for the window; already-sent detection (server
 * destroys draft on submit → a retry that finds no draft = it was sent).
 * Local drafts (compose autosave) live here too (OutboxKind.LOCAL_DRAFT).
 */
@Singleton
class OutboxRepository @Inject constructor(
    private val outboxDao: OutboxDao,
    private val accountDao: AccountDao,
    private val identityDao: IdentityDao,
    private val mailboxDao: MailboxDao,
    private val accountRepository: AccountRepository,
    private val jmap: JmapClient,
    private val appearanceRepository: AppearanceRepository,
    private val attachmentReader: AttachmentReader,
) {
    private val json: Json = Http.json

    fun observeActive(accountId: String): Flow<List<OutboxEntity>> = outboxDao.observeActive(accountId)
    fun observeLocalDrafts(accountId: String): Flow<List<OutboxEntity>> = outboxDao.observeLocalDrafts(accountId)

    suspend fun get(rowId: Long): OutboxEntity? = outboxDao.get(rowId)
    suspend fun byClientDraftId(clientId: String): OutboxEntity? = outboxDao.byClientDraftId(clientId)

    // ------------------------------------------------------------- drafting

    data class DraftData(
        val accountId: String,
        val identityId: String?,
        val fromEmail: String,
        val fromName: String?,
        val to: List<String>,
        val cc: List<String>,
        val bcc: List<String>,
        val subject: String,
        val bodyText: String,
        val inReplyTo: String?,
        val references: List<String>,
        val attachments: List<PendingAttachment>,
    )

    data class PendingAttachment(
        val localUri: String?,     // content:// staged copy (to upload)
        val name: String,
        val size: Long,
        val type: String,
        val blobId: String? = null, // set after upload
        val bytes: ByteArray? = null, // in-memory bytes (small picks)
    )

    /** Creates or updates a LOCAL draft (compose autosave). */
    suspend fun saveLocalDraft(existing: OutboxEntity?, draft: DraftData): Long {
        val entity = (existing ?: OutboxEntity(
            accountId = draft.accountId,
            clientDraftId = "d-${UUID.randomUUID()}",
            kind = OutboxKind.LOCAL_DRAFT,
            identityId = null,
            fromEmail = draft.fromEmail,
            fromName = null,
        )).copy(
            accountId = draft.accountId,
            identityId = draft.identityId,
            fromEmail = draft.fromEmail,
            fromName = draft.fromName,
            toJson = json.encodeToString(draft.to),
            ccJson = json.encodeToString(draft.cc),
            bccJson = json.encodeToString(draft.bcc),
            subject = draft.subject,
            bodyText = draft.bodyText,
            inReplyTo = draft.inReplyTo,
            referencesJson = json.encodeToString(draft.references),
            attachmentsJson = json.encodeToString(draft.attachments.map { it.toJson() }),
            state = OutboxState.PENDING,
            updatedAt = System.currentTimeMillis(),
        )
        return outboxDao.upsert(entity)
    }

    private fun PendingAttachment.toJson(): String =
        json.encodeToString(OutboxAttachmentDto.serializer(), OutboxAttachmentDto(localUri, name, size, type, blobId))

    // --------------------------------------------------------------- sending

    /** Converts a draft/compose state into a SEND pipeline entry with undo window. */
    suspend fun enqueueSend(draft: DraftData): Long {
        val undoSeconds = appearanceRepository.settings.value.undoSendSeconds
        val entity = OutboxEntity(
            accountId = draft.accountId,
            kind = OutboxKind.SEND,
            clientDraftId = "s-${UUID.randomUUID()}",
            identityId = draft.identityId,
            fromEmail = draft.fromEmail,
            fromName = draft.fromName,
            toJson = json.encodeToString(draft.to),
            ccJson = json.encodeToString(draft.cc),
            bccJson = json.encodeToString(draft.bcc),
            subject = draft.subject,
            bodyText = draft.bodyText,
            inReplyTo = draft.inReplyTo,
            referencesJson = json.encodeToString(draft.references),
            attachmentsJson = json.encodeToString(draft.attachments.map { it.toJson() }),
            sendStep = SendStep.UPLOAD_ATTACHMENTS,
            state = if (undoSeconds > 0) OutboxState.HOLD_UNDO else OutboxState.PENDING,
            undoDeadline = if (undoSeconds > 0) System.currentTimeMillis() + undoSeconds * 1000L else 0,
        )
        return outboxDao.upsert(entity)
    }

    /** Undo-send: cancel before SUBMIT; returns the draft for re-editing. */
    suspend fun cancelSend(rowId: Long): OutboxEntity? {
        val item = outboxDao.get(rowId) ?: return null
        if (item.state == OutboxState.SENDING && item.sendStep != SendStep.SUBMIT) return null
        val draft = item.copy(
            kind = OutboxKind.LOCAL_DRAFT,
            state = OutboxState.PENDING,
            sendStep = SendStep.UPLOAD_ATTACHMENTS,
            undoDeadline = 0,
        )
        outboxDao.delete(rowId)
        return draft.copy(rowId = outboxDao.upsert(draft))
    }

    /** Retry a parked/failed item (manual). */
    suspend fun retry(rowId: Long) {
        val item = outboxDao.get(rowId) ?: return
        outboxDao.upsert(item.copy(state = OutboxState.PENDING, attempts = 0, lastError = null, updatedAt = System.currentTimeMillis()))
    }

    suspend fun discard(rowId: Long) {
        outboxDao.delete(rowId)
    }

    /**
     * Drives one pipeline pass for all actionable rows of an account.
     * Called by OutboxWorker (on send, periodic safety net).
     */
    suspend fun pump(accountId: String): Boolean {
        val account = accountDao.get(accountId) ?: return false
        if (account.needsReauth) return false
        val inFlight = outboxDao.inFlight(accountId)
        var anyWork = false
        for (item in inFlight) {
            when (item.state) {
                OutboxState.HOLD_UNDO -> {
                    if (item.undoDeadline <= System.currentTimeMillis()) {
                        outboxDao.upsert(item.copy(state = OutboxState.PENDING, updatedAt = System.currentTimeMillis()))
                        anyWork = true
                    }
                }
                OutboxState.PENDING, OutboxState.SENDING -> {
                    if (item.state == OutboxState.HOLD_UNDO) continue
                    advance(item, account)
                    anyWork = true
                }
                else -> Unit
            }
        }
        return anyWork
    }

    /**
     * Advances a single item one step. Resume-safe: each step reads the row's
     * sendStep and continues from there (process death → next pump resumes).
     */
    private suspend fun advance(item: OutboxEntity, account: cfd.invokeil.mail.data.local.AccountEntity) {
        if (item.state == OutboxState.PENDING) {
            outboxDao.upsert(item.copy(state = OutboxState.SENDING, updatedAt = System.currentTimeMillis()))
        }
        try {
            val session = accountRepository.cachedSession(item.accountId) ?: accountRepository.fetchSession(account)
            val cred = accountRepository.credentialFor(account)
            val api = jmap.resolveUrl(account.serverUrl, session.apiUrl)
            val jmapAccountId = accountRepository.jmapAccountIdFor(account, session)
            var current = outboxDao.get(item.rowId) ?: return

            // STEP 1: uploads
            if (current.sendStep == SendStep.UPLOAD_ATTACHMENTS) {
                val attachments = current.attachmentsJson.parseAttachmentMeta().toMutableList()
                val pendings = current.attachmentsJson.parsePending().toMutableList()
                for ((i, p) in pendings.withIndex()) {
                    if (attachments.getOrNull(i)?.blobId != null) continue
                    val bytes = (if (p.localUri != null) attachmentReader.read(p.localUri!!, p.name) else p.bytes)
                        ?: throw AppError.Validation("Attachment \"${p.name}\" is no longer available.")
                    val up = jmap.upload(jmap.resolveUrl(account.serverUrl, session.uploadUrl), cred, bytes, p.type, p.name)
                    if (i < attachments.size) attachments[i] = attachments[i].copy(blobId = up.blobId)
                    pendings[i] = p.copy(blobId = up.blobId)
                }
                current = current.copy(
                    attachmentsJson = encodeAttachments(attachments, pendings),
                    sendStep = SendStep.CREATE_DRAFT,
                )
                outboxDao.upsert(current)
            }

            // STEP 2: Email/set create draft
            if (current.sendStep == SendStep.CREATE_DRAFT && current.draftEmailId == null) {
                val draftsMb = mailboxDao.byRole(item.accountId, "drafts")
                val addresses = buildJsonArray {
                    json.decodeFromString<List<String>>(current.toJson).forEach { add(buildJsonObject { put("email", it) }) }
                }
                val payload = buildJsonObject {
                    put("accountId", jmapAccountId)
                    put("create", buildJsonObject {
                        put(current.clientDraftId, buildJsonObject {
                            if (draftsMb != null) put("mailboxIds", buildJsonObject { put(draftsMb.id, true) })
                            put("from", buildJsonArray { add(buildJsonObject { put("email", current.fromEmail) }) })
                            put("to", addresses)
                            put("subject", current.subject.ifBlank { "" })
                            put("keywords", buildJsonObject { put("\$draft", true) })
                            put("bodyValues", buildJsonObject {
                                put("body", buildJsonObject {
                                    put("value", current.bodyText)
                                    put("isEncodingProblem", false)
                                    put("isTruncated", false)
                                })
                            })
                            current.inReplyTo?.let { put("inReplyTo", it) }
                            current.referencesJson?.takeIf { it != "[]" }?.let { refs ->
                                put("references", buildJsonArray {
                                    json.decodeFromString<List<String>>(refs).forEach { r -> add(JsonPrimitive(r)) }
                                })
                            }
                            val attachments = current.attachmentsJson.parseAttachmentMeta().filter { it.blobId != null }
                            if (attachments.isNotEmpty()) {
                                put("attachments", buildJsonArray {
                                    attachments.forEach { a ->
                                        add(buildJsonObject {
                                            put("blobId", a.blobId!!)
                                            put("type", a.type ?: "application/octet-stream")
                                            put("name", a.name)
                                            put("size", a.size ?: 0L)
                                            put("disposition", "attachment")
                                        })
                                    }
                                })
                            }
                        })
                    })
                }
                val b = jmap.methodCallBuilder()
                val (setId, _) = b.add("Email/set", payload)
                val responses = jmap.request(api, cred, b.build(), listOf(JmapClient.USING, JmapClient.USING_MAIL, JmapClient.USING_SUBMISSION))
                val result = jmap.responseFor(responses, setId)
                val created = (result["created"] as? kotlinx.serialization.json.JsonObject)?.get(current.clientDraftId) as? kotlinx.serialization.json.JsonObject
                    ?: throw AppError.UnexpectedResponse("The server refused the draft (${(result["notCreated"] as? kotlinx.serialization.json.JsonObject)?.keys?.joinToString(", ") ?: "unknown"}).")
                val draftId = (created["id"] as? JsonPrimitive)?.content
                    ?: throw AppError.UnexpectedResponse("Draft creation returned no id.")
                current = current.copy(draftEmailId = draftId, sendStep = SendStep.SUBMIT)
                outboxDao.upsert(current)
            }

            // STEP 3: EmailSubmission/set
            if (current.sendStep == SendStep.SUBMIT) {
                val draftId = current.draftEmailId
                    ?: throw AppError.Validation("Send pipeline lost the draft reference.")
                val recipients = buildJsonArray {
                    json.decodeFromString<List<String>>(current.toJson).forEach { add(buildJsonObject { put("email", it) }) }
                    json.decodeFromString<List<String>>(current.ccJson).forEach { add(buildJsonObject { put("email", it) }) }
                    json.decodeFromString<List<String>>(current.bccJson).forEach { add(buildJsonObject { put("email", it) }) }
                }
                val payload = buildJsonObject {
                    put("accountId", jmapAccountId)
                    put("create", buildJsonObject {
                        put(current.clientDraftId, buildJsonObject {
                            put("emailId", draftId)
                            put("envelope", buildJsonObject {
                                put("mailFrom", buildJsonObject { put("email", current.fromEmail) })
                                put("mailTo", recipients)
                            })
                        })
                    })
                    put("onSuccessDestroyEmail", true)
                }
                val b = jmap.methodCallBuilder()
                val (subId, _) = b.add("EmailSubmission/set", payload)
                val responses = jmap.request(api, cred, b.build(), listOf(JmapClient.USING, JmapClient.USING_MAIL, JmapClient.USING_SUBMISSION))
                val result = jmap.responseFor(responses, subId)
                val notCreated = result["notCreated"] as? kotlinx.serialization.json.JsonObject
                if (notCreated != null && notCreated.containsKey(current.clientDraftId)) {
                    val problem = notCreated[current.clientDraftId] as? kotlinx.serialization.json.JsonObject
                    // Draft already gone = the mail WAS sent on a previous attempt (already-sent detection).
                    if ((problem?.get("type") as? JsonPrimitive)?.content == "notFound") {
                        outboxDao.mark(item.rowId, OutboxState.DONE, null, System.currentTimeMillis())
                        return
                    }
                    throw AppError.Server((problem?.get("detail") as? JsonPrimitive)?.content ?: "The server refused to send this mail.")
                }
                outboxDao.mark(item.rowId, OutboxState.DONE, null, System.currentTimeMillis())
            }
        } catch (e: Throwable) {
            val appErr = normalize(e)
            val fresh = outboxDao.get(item.rowId)
            if (fresh != null) {
                val attempts = fresh.attempts + 1
                val next = when {
                    appErr is AppError.Unauthorized -> fresh.copy(state = OutboxState.PENDING, lastError = "Waiting for you to sign in again.", updatedAt = System.currentTimeMillis())
                    appErr is AppError.RateLimited -> fresh.copy(state = OutboxState.PENDING, lastError = "The server asked to slow down; retrying soon.", updatedAt = System.currentTimeMillis())
                    appErr is AppError.Offline -> fresh.copy(state = OutboxState.PENDING, lastError = "Offline — will send when connected.", updatedAt = System.currentTimeMillis())
                    attempts >= MAX_ATTEMPTS -> fresh.copy(state = OutboxState.PARKED, attempts = attempts, lastError = appErr.detail, updatedAt = System.currentTimeMillis())
                    else -> fresh.copy(state = OutboxState.PENDING, attempts = attempts, lastError = appErr.detail, updatedAt = System.currentTimeMillis())
                }
                outboxDao.upsert(next)
            }
        }
    }

    private fun encodeAttachments(metas: List<AttachmentMeta>, pendings: List<PendingAttachment>): String {
        val combined = pendings.mapIndexed { i, p ->
            OutboxAttachmentDto(p.localUri, p.name, p.size, p.type, metas.getOrNull(i)?.blobId ?: p.blobId)
        }
        return json.encodeToString(ListSerializer(OutboxAttachmentDto.serializer()), combined)
    }

    // ------------------------------------------------------------------ undo timer

    suspend fun undoSecondsRemaining(item: OutboxEntity): Int {
        if (item.state != OutboxState.HOLD_UNDO) return 0
        return ((item.undoDeadline - System.currentTimeMillis()) / 1000L).toInt().coerceAtLeast(0)
    }

    /** Saves a server-side draft edit (Email/set update on existing draft). */
    suspend fun pushDraftEdit(item: OutboxEntity): Result<Unit> {
        val account = accountDao.get(item.accountId) ?: return Result.failure(AppError.NotFound("Account removed."))
        return try {
            val session = accountRepository.cachedSession(item.accountId) ?: accountRepository.fetchSession(account)
            val cred = accountRepository.credentialFor(account)
            val api = jmap.resolveUrl(account.serverUrl, session.apiUrl)
            val jmapAccountId = accountRepository.jmapAccountIdFor(account, session)
            val draftId = item.draftEmailId
            if (draftId == null) {
                // No server draft yet: create one so edits sync (reuses pipeline CREATE_DRAFT by state)
                val b = jmap.methodCallBuilder()
                val payload = buildJsonObject {
                    put("accountId", jmapAccountId)
                    put("create", buildJsonObject {
                        put(item.clientDraftId, buildJsonObject {
                            put("mailboxIds", buildJsonObject { mailboxDao.byRole(item.accountId, "drafts")?.let { put(it.id, true) } })
                            put("from", buildJsonArray { add(buildJsonObject { put("email", item.fromEmail) }) })
                            put("to", buildJsonArray { json.decodeFromString<List<String>>(item.toJson).forEach { add(buildJsonObject { put("email", it) }) } })
                            put("subject", item.subject)
                            put("keywords", buildJsonObject { put("\$draft", true) })
                            put("bodyValues", buildJsonObject {
                                put("body", buildJsonObject { put("value", item.bodyText) })
                            })
                        })
                    })
                }
                b.add("Email/set", payload)
                jmap.request(api, cred, b.build(), listOf(JmapClient.USING, JmapClient.USING_MAIL, JmapClient.USING_SUBMISSION))
            } else {
                val b = jmap.methodCallBuilder()
                b.add("Email/set", buildJsonObject {
                    put("accountId", jmapAccountId)
                    put("update", buildJsonObject {
                        put(draftId, buildJsonObject {
                            put("subject", item.subject)
                            put("bodyValues", buildJsonObject {
                                put("body", buildJsonObject { put("value", item.bodyText) })
                            })
                            put("to", buildJsonArray { json.decodeFromString<List<String>>(item.toJson).forEach { add(buildJsonObject { put("email", it) }) } })
                        })
                    })
                })
                jmap.request(api, cred, b.build(), listOf(JmapClient.USING, JmapClient.USING_MAIL, JmapClient.USING_SUBMISSION))
            }
            Result.success(Unit)
        } catch (e: Throwable) {
            Result.failure(normalize(e))
        }
    }

    companion object {
        const val MAX_ATTEMPTS = 5
    }
}

/** Wire format for outbox attachment entries. */
@kotlinx.serialization.Serializable
data class OutboxAttachmentDto(
    val localUri: String? = null,
    val name: String = "",
    val size: Long = 0,
    val type: String = "application/octet-stream",
    val blobId: String? = null,
)

private fun String.parsePending(): List<OutboxRepository.PendingAttachment> = try {
    Http.json.decodeFromString(ListSerializer(OutboxAttachmentDto.serializer()), this).map {
        OutboxRepository.PendingAttachment(it.localUri, it.name, it.size, it.type, it.blobId, null)
    }
} catch (_: Exception) {
    emptyList()
}

private fun String.parseAttachmentMetaOrEmpty(): AttachmentMetaList = this.parseAttachmentMeta()

/** Reads staged attachment bytes (content:// copy) at send/upload time. */
interface AttachmentReader {
    suspend fun read(localUri: String, name: String): ByteArray?
}
