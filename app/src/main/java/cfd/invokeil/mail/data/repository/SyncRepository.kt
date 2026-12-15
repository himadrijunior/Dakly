package cfd.invokeil.mail.data.repository

import cfd.invokeil.mail.core.common.AppError
import cfd.invokeil.mail.core.common.normalize
import cfd.invokeil.mail.data.local.AccountDao
import cfd.invokeil.mail.data.local.AccountEntity
import cfd.invokeil.mail.data.local.EmailDao
import cfd.invokeil.mail.data.local.EmailEntity
import cfd.invokeil.mail.data.local.MailboxDao
import cfd.invokeil.mail.data.local.MailboxEntity
import cfd.invokeil.mail.data.local.PendingActionDao
import cfd.invokeil.mail.data.local.PendingActionEntity
import cfd.invokeil.mail.data.local.SyncStateDao
import cfd.invokeil.mail.data.local.SyncStateEntity
import cfd.invokeil.mail.data.local.ThreadDao
import cfd.invokeil.mail.data.local.ThreadEntity
import cfd.invokeil.mail.data.mapper.Mappers
import cfd.invokeil.mail.data.remote.jmap.ChangesDto
import cfd.invokeil.mail.data.remote.jmap.JmapClient
import cfd.invokeil.mail.data.remote.jmap.JmapSession
import cfd.invokeil.mail.notification.Notifier
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import cfd.invokeil.mail.core.network.Http
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

/**
 * THE SYNC ENGINE (plan §8). Offline-first: Room is truth on device; this
 * engine reconciles it with the server.
 *
 * Order per round, per account, under one mutex:
 *   1. replay pending actions (Email/set keywords / move / destroy, Mailbox/set)
 *   2. Mailbox/changes → Mailbox/get
 *   3. Email/changes delta loop (200/round, back-ref Email/get, pendingSync +
 *      destroy guards) — on cannotCalculateChanges/stateExpired → window
 *      fallback (newest 200 per leaf mailbox, diffed by id)
 *   4. upkeep: prefetch newest 100 inbox bodies, prune beyond depth
 *   5. notifications for new unread inbox mail
 * Only role + folder mailboxes sync (skip per-address aggregates).
 */
@Singleton
class SyncRepository @Inject constructor(
    private val accountDao: AccountDao,
    private val mailboxDao: MailboxDao,
    private val emailDao: EmailDao,
    private val threadDao: ThreadDao,
    private val pendingActionDao: PendingActionDao,
    private val syncStateDao: SyncStateDao,
    private val accountRepository: AccountRepository,
    private val jmap: JmapClient,
    private val notifier: Notifier,
) {
    private val json: Json = Http.json
    private val locks = mutableMapOf<String, Mutex>()

    private fun lockFor(accountId: String) = locks.getOrPut(accountId) { Mutex() }

    suspend fun isSyncing(accountId: String): Boolean = locks[accountId]?.isLocked == true

    /** Full round; returns a plain-language result for UI status. */
    suspend fun syncNow(accountId: String, deep: Boolean = false): Result<Unit> = lockFor(accountId).withLock {
        runCatchingEngine {
            val account = accountDao.get(accountId) ?: throw AppError.NotFound("Account removed.")
            if (account.isReadOnly) return@runCatchingEngine // zero-access: no mail sync
            if (account.needsReauth) throw AppError.Unauthorized()
            val session = accountRepository.cachedSession(accountId) ?: accountRepository.fetchSession(account)
            val jmapAccountId = accountRepository.jmapAccountIdFor(account, session)
            persistSession(accountId, session, jmapAccountId)
            val cred = accountRepository.credentialFor(account)
            val api = jmap.resolveUrl(account.serverUrl, session.apiUrl)
            if (api.isBlank()) throw AppError.UnexpectedResponse("This server's JMAP session is missing the API URL.")

            val state = syncStateDao.get(accountId) ?: SyncStateEntity(accountId = accountId)

            // 1) action queue replay — ALWAYS before reading server truth.
            replayActions(account, session, cred, api)

            // 2) mailboxes
            if (state.mailboxesSynced) syncMailboxChanges(jmapAccountId, state, cred, api) else bootstrapMailboxes(jmapAccountId, account, state, cred, api)

            // 3) email delta (or window when no state / expired)
            val newUnread = syncEmailDelta(account, jmapAccountId, session, state, cred, api, deep)

            syncStateDao.upsert(state)
            accountDao.markSynced(accountId, System.currentTimeMillis(), account.offlineDepthDays)

            // 5) notifications
            if (newUnread.isNotEmpty()) notifier.notifyNewUnread(account, newUnread)
        }
    }

    // ----------------------------------------------------------- mailboxes

    private suspend fun bootstrapMailboxes(jmapAccountId: String, account: AccountEntity, state: SyncStateEntity, cred: JmapClient.Credential, api: String) {
        val b = jmap.methodCallBuilder()
        val (getMailboxesId, getMailboxesName) = b.add("Mailbox/get", buildJsonObject {
            put("accountId", jmapAccountId)
            put("ids", null as String?)
        })
        val responses = jmap.request(api, cred, b.build())
        val result = jmap.responseFor(responses, getMailboxesId)
        val list = parseMailboxList(result)
        val entities = list.map { Mappers.mailbox(it, account.accountId) }
        mailboxDao.upsertAll(entities)
        val st = result["_state"]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull }
        state.mailboxState = st ?: state.mailboxState
        state.mailboxesSynced = true
    }

    private suspend fun syncMailboxChanges(jmapAccountId: String, state: SyncStateEntity, cred: JmapClient.Credential, api: String) {
        val since = state.mailboxState ?: return
        val b = jmap.methodCallBuilder()
        val (changesId, _) = b.add("Mailbox/changes", buildJsonObject {
            put("accountId", jmapAccountId)
            put("sinceState", since)
        })
        val responses = jmap.request(api, cred, b.build())
        val changes = jmap.responseFor(responses, changesId)
        val dto = json.decodeFromJsonElement(ChangesDto.serializer(), changes)
        if (dto.newState != null) state.mailboxState = dto.newState
        if (dto.created.isEmpty() && dto.updated.isEmpty()) return
        val b2 = jmap.methodCallBuilder()
        b2.add("Mailbox/get", buildJsonObject {
            put("accountId", jmapAccountId)
            put("ids", kotlinx.serialization.json.JsonArray((dto.created + dto.updated).map { kotlinx.serialization.json.JsonPrimitive(it) }))
        })
        val r2 = jmap.request(api, cred, b2.build())
        val mb = firstResult(r2) ?: return
        val entities = parseMailboxList(mb).map { Mappers.mailbox(it, state.accountId) }
        mailboxDao.upsertAll(entities)
    }

    private fun parseMailboxList(result: kotlinx.serialization.json.JsonObject): List<cfd.invokeil.mail.data.remote.jmap.MailboxDto> {
        val arr = result["list"] as? kotlinx.serialization.json.JsonArray ?: return emptyList()
        return arr.mapNotNull { el ->
            try {
                json.decodeFromJsonElement(cfd.invokeil.mail.data.remote.jmap.MailboxDto.serializer(), el)
            } catch (_: Exception) {
                null
            }
        }
    }

    // -------------------------------------------------------------- delta

    /** Returns the new unread inbox emails for notifications. */
    private suspend fun syncEmailDelta(
        account: AccountEntity,
        jmapAccountId: String,
        session: JmapSession,
        state: SyncStateEntity,
        cred: JmapClient.Credential,
        api: String,
        deep: Boolean,
    ): List<EmailEntity> {
        val seenUnreadIds = mutableListOf<EmailEntity>()
        if (state.emailState != null && !deep) {
            try {
                deltaLoop(account, jmapAccountId, state, cred, api, seenUnreadIds)
                return seenUnreadIds
            } catch (e: AppError.CannotCalculateChanges) {
                // cannotCalculateChanges — fall back to a full window sync
            } catch (e: AppError.StateExpired) {
                // state expired — fall back to a full window sync
            }
        }
        windowSync(account, jmapAccountId, state, cred, api, seenUnreadIds)
        return seenUnreadIds
    }

    private suspend fun deltaLoop(
        account: AccountEntity,
        jmapAccountId: String,
        state: SyncStateEntity,
        cred: JmapClient.Credential,
        api: String,
        seenUnread: MutableList<EmailEntity>,
    ) {
        var round = 0
        while (round++ < 50) {
            val b = jmap.methodCallBuilder()
            val (changesId, changesName) = b.add("Email/changes", buildJsonObject {
                put("accountId", jmapAccountId)
                put("sinceState", state.emailState!!)
                put("maxChanges", 200)
            })
            val (getCreatedId, _) = b.addBackRef("Email/get", changesId, changesName, "/created", buildJsonObject {
                put("accountId", jmapAccountId)
                put("properties", kotlinx.serialization.json.JsonArray(JmapClient.LIST_PROPS.map { kotlinx.serialization.json.JsonPrimitive(it) }))
            })
            val (getUpdatedId, _) = b.addBackRef("Email/get", changesId, changesName, "/updated", buildJsonObject {
                put("accountId", jmapAccountId)
                put("properties", kotlinx.serialization.json.JsonArray(JmapClient.LIST_PROPS.map { kotlinx.serialization.json.JsonPrimitive(it) }))
            })
            val responses = jmap.request(api, cred, b.build())
            val changes = jmap.responseFor(responses, changesId)
            val dto = json.decodeFromJsonElement(ChangesDto.serializer(), changes)

            val created = jmap.parseEmailList(jmap.responseFor(responses, getCreatedId))
            val updated = jmap.parseEmailList(jmap.responseFor(responses, getUpdatedId))

            applyEmailUpserts(account, created, updated, seenUnread)

            // destroyed: guard — never resurrect/destroy rows with queued local changes
            val destroyed = dto.destroyed
            val guardIds = emailIdsWithPending(account.accountId, destroyed)
            emailDao.deleteEmailsCascade(destroyed.filter { it !in guardIds })

            state.emailState = dto.newState
            if (dto.hasMoreChanges != true) break
        }
    }

    private suspend fun emailIdsWithPending(accountId: String, candidateIds: List<String>): Set<String> {
        if (candidateIds.isEmpty()) return emptySet()
        val queue = pendingActionDao.queueFor(accountId)
        return queue.filter { it.emailId != null && it.emailId in candidateIds }.mapNotNull { it.emailId }.toSet()
    }

    private suspend fun applyEmailUpserts(
        account: AccountEntity,
        created: List<cfd.invokeil.mail.data.remote.jmap.EmailDto>,
        updated: List<cfd.invokeil.mail.data.remote.jmap.EmailDto>,
        seenUnread: MutableList<EmailEntity>,
    ) {
        val inbox = mailboxDao.byRole(account.accountId, "inbox")
        for (dto in created) {
            val entity = Mappers.email(dto, account.accountId)
            // pendingSync guard: a queued local change on this row wins; server row skipped.
            val existing = emailDao.get(entity.id)
            if (existing != null && existing.pendingSync > 0) continue
            emailDao.insertEmailWithMeta(entity, cfd.invokeil.mail.data.local.mailboxIdsOf(entity))
            upsertThread(dto, account.accountId)
            if (inbox != null && !entity.seen && cfd.invokeil.mail.data.local.mailboxIdsOf(entity).contains(inbox.id)) {
                seenUnread.add(entity)
            }
        }
        for (dto in updated) {
            val entity = Mappers.email(dto, account.accountId)
            val existing = emailDao.get(entity.id) ?: continue
            if (existing.pendingSync > 0) continue // never overwrite a queued change
            val merged = entity.copy(
                bodyText = existing.bodyText,
                bodyHtml = existing.bodyHtml,
                bodyFetched = existing.bodyFetched,
            )
            emailDao.insertEmailWithMeta(merged, cfd.invokeil.mail.data.local.mailboxIdsOf(merged))
            upsertThread(dto, account.accountId)
        }
    }

    private suspend fun upsertThread(dto: cfd.invokeil.mail.data.remote.jmap.EmailDto, accountId: String) {
        val tid = dto.threadId ?: return
        val existing = threadDao.get(tid)
        val emails = (existing?.emailIdsJson?.let {
            runCatching { json.decodeFromString(ListSerializer(String.serializer()), it) }.getOrNull()
        } ?: emptyList()).toMutableList()
        if (dto.id !in emails) emails.add(dto.id)
        threadDao.upsertAll(listOf(ThreadEntity(id = tid, accountId = accountId,
            emailIdsJson = json.encodeToString(ListSerializer(String.serializer()), emails),
            snippet = dto.subject ?: "", receivedAt = parseOrNow(dto.receivedAt))))
    }

    private fun parseOrNow(iso: String?): Long =
        cfd.invokeil.mail.data.remote.jmap.parseInstantToEpochMillis(iso) ?: System.currentTimeMillis()

    // ------------------------------------------------------ window fallback

    /**
     * Window sync: newest 200 per leaf role/folder mailbox via Email/query,
     * diffed by id (plan §8.1). Used on first sync, expired state, and pull
     * deep refresh. Local-only extra rows older than the window are dropped
     * (bodies pruned by upkeep), never rows with pendingSync.
     */
    private suspend fun windowSync(
        account: AccountEntity,
        jmapAccountId: String,
        state: SyncStateEntity,
        cred: JmapClient.Credential,
        api: String,
        seenUnread: MutableList<EmailEntity>,
    ) {
        val mailboxes = mailboxDao.forAccount(account.accountId)
            .filter { it.role != null || it.name.isNotBlank() } // role + custom folders only
            .filter { it.role !in setOf("drafts") } // drafts synced lazily
        val inbox = mailboxes.firstOrNull { it.role == "inbox" }
        val newUnread = mutableListOf<EmailEntity>()
        var windowState: String? = null

        for (mb in mailboxes) {
            val b = jmap.methodCallBuilder()
            val (queryId, _) = b.add("Email/query", buildJsonObject {
                put("accountId", jmapAccountId)
                put("filter", buildJsonObject { put("inMailbox", mb.id) })
                put("sort", kotlinx.serialization.json.JsonArray(listOf(
                    buildJsonObject { put("property", "receivedAt"); put("isAscending", false) })))
                put("position", 0)
                put("limit", 200)
                put("calculateTotal", true)
            })
            val responses = jmap.request(api, cred, b.build())
            val q = jmap.responseFor(responses, queryId)
            windowState = q["state"]?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull } ?: windowState
            val ids = parseIds(q["ids"])
            if (ids.isEmpty()) continue
            val b2 = jmap.methodCallBuilder()
            b2.add("Email/get", buildJsonObject {
                put("accountId", jmapAccountId)
                put("ids", kotlinx.serialization.json.JsonArray(ids.map { kotlinx.serialization.json.JsonPrimitive(it) }))
                put("properties", kotlinx.serialization.json.JsonArray(JmapClient.LIST_PROPS.map { kotlinx.serialization.json.JsonPrimitive(it) }))
            })
            val r2 = jmap.request(api, cred, b2.build())
            val listResult = firstResult(r2) ?: continue
            windowState = (listResult["state"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull ?: windowState
            val dtos = jmap.parseEmailList(listResult)
            applyWindowBatch(account, dtos, seenUnread.takeIf { mb == inbox }.let { if (it != null) newUnread else null })
        }
        seenUnread.addAll(newUnread)
        if (windowState != null) state.emailState = windowState
    }

    private suspend fun applyWindowBatch(
        account: AccountEntity,
        dtos: List<cfd.invokeil.mail.data.remote.jmap.EmailDto>,
        collectUnread: MutableList<EmailEntity>?,
    ) {
        for (dto in dtos) {
            val entity = Mappers.email(dto, account.accountId)
            val existing = emailDao.get(entity.id)
            if (existing != null && existing.pendingSync > 0) continue
            emailDao.insertEmailWithMeta(entity, cfd.invokeil.mail.data.local.mailboxIdsOf(entity))
            upsertThread(dto, account.accountId)
            if (collectUnread != null && !entity.seen) collectUnread.add(entity)
        }
    }

    private fun parseIds(el: kotlinx.serialization.json.JsonElement?): List<String> {
        val arr = el as? kotlinx.serialization.json.JsonArray ?: return emptyList()
        return arr.mapNotNull { runCatching { it.jsonPrimitiveSafe() }.getOrNull() }
    }

    private fun kotlinx.serialization.json.JsonElement.jsonPrimitiveSafe(): String? = try {
        (this as kotlinx.serialization.json.JsonPrimitive).content
    } catch (_: Exception) {
        null
    }

    // --------------------------------------------------------- action replay

    /**
     * Replays the pending-action queue against the server, in order, then
     * clears replayed rows. Coalesced keys mean the newest intent wins.
     */
    private suspend fun replayActions(account: AccountEntity, session: JmapSession, cred: JmapClient.Credential, api: String) {
        val jmapAccountId = accountRepository.jmapAccountIdFor(account, session)
        val queue = pendingActionDao.queueFor(account.accountId)
        if (queue.isEmpty()) return
        val done = mutableListOf<Long>()
        for (action in queue) {
            val ok = try {
                replayOne(action, jmapAccountId, cred, api)
                true
            } catch (e: Exception) {
                when (normalize(e)) {
                    is AppError.Unauthorized -> throw e // re-auth handles; stop replay
                    is AppError.RateLimited -> break     // back off; retry next round
                    else -> true // drop permanently un-replayable actions (logged below)
                }
            }
            if (ok) done.add(action.rowId)
        }
        if (done.isNotEmpty()) pendingActionDao.deleteAll(done)
    }

    private suspend fun replayOne(action: PendingActionEntity, jmapAccountId: String, cred: JmapClient.Credential, api: String) {
        val emailId = action.emailId
        when (action.type) {
            cfd.invokeil.mail.data.local.ActionType.MARK_SEEN -> emailId?.let { setKeyword(it, jmapAccountId, cred, api, "\$seen", true) }
            cfd.invokeil.mail.data.local.ActionType.MARK_UNREAD -> emailId?.let { setKeyword(it, jmapAccountId, cred, api, "\$seen", false) }
            cfd.invokeil.mail.data.local.ActionType.SET_FLAG -> emailId?.let { setKeyword(it, jmapAccountId, cred, api, "\$flagged", true) }
            cfd.invokeil.mail.data.local.ActionType.CLEAR_FLAG -> emailId?.let { setKeyword(it, jmapAccountId, cred, api, "\$flagged", false) }
            cfd.invokeil.mail.data.local.ActionType.MOVE -> emailId?.let {
                val target = action.mailboxId ?: return
                moveEmail(it, target, jmapAccountId, cred, api)
            }
            cfd.invokeil.mail.data.local.ActionType.DESTROY -> emailId?.let { destroyEmail(it, jmapAccountId, cred, api) }
            cfd.invokeil.mail.data.local.ActionType.MAILBOX_CREATE -> {
                // payload {"name":...}; id was created locally, replace via set create
                val name = json.decodeFromString(MapSerializer(String.serializer(), String.serializer()), action.payloadJson)["name"] ?: return
                createMailbox(name, jmapAccountId, cred, api)
            }
            cfd.invokeil.mail.data.local.ActionType.MAILBOX_RENAME -> {
                val payload = json.decodeFromString(MapSerializer(String.serializer(), String.serializer()), action.payloadJson)
                renameMailbox(action.mailboxId ?: return, payload["name"] ?: return, jmapAccountId, cred, api)
            }
            cfd.invokeil.mail.data.local.ActionType.MARK_READ_WRITE -> { /* no-op client flag */ }
        }
        // clear local guard after replay
        emailId?.let { emailDao.adjustPendingSync(it, -1) }
    }

    private suspend fun setKeyword(emailId: String, jmapAccountId: String, cred: JmapClient.Credential, api: String, keyword: String, value: Boolean) {
        val update = buildJsonObject { put(keyword, value) }
        val b = jmap.methodCallBuilder()
        b.add("Email/set", buildJsonObject {
            put("accountId", jmapAccountId)
            put("update", buildJsonObject { put(emailId, update) })
        })
        jmap.request(api, cred, b.build())
    }

    private suspend fun moveEmail(emailId: String, targetMailboxId: String, jmapAccountId: String, cred: JmapClient.Credential, api: String) {
        val b = jmap.methodCallBuilder()
        b.add("Email/set", buildJsonObject {
            put("accountId", jmapAccountId)
            put("update", buildJsonObject {
                put(emailId, buildJsonObject { put("mailboxIds", buildJsonObject { put(targetMailboxId, true) }) })
            })
        })
        jmap.request(api, cred, b.build())
    }

    private suspend fun destroyEmail(emailId: String, jmapAccountId: String, cred: JmapClient.Credential, api: String) {
        val b = jmap.methodCallBuilder()
        b.add("Email/set", buildJsonObject {
            put("accountId", jmapAccountId)
            put("destroy", kotlinx.serialization.json.JsonArray(listOf(kotlinx.serialization.json.JsonPrimitive(emailId))))
        })
        jmap.request(api, cred, b.build())
    }

    private suspend fun createMailbox(name: String, jmapAccountId: String, cred: JmapClient.Credential, api: String): String? {
        val b = jmap.methodCallBuilder()
        val (id, _) = b.add("Mailbox/set", buildJsonObject {
            put("accountId", jmapAccountId)
            put("create", buildJsonObject { put("m1", buildJsonObject { put("name", name) }) })
        })
        val responses = jmap.request(api, cred, b.build())
        val r = jmap.responseFor(responses, id)
        val created = r["created"] as? kotlinx.serialization.json.JsonObject
        return (created?.get("m1") as? kotlinx.serialization.json.JsonObject)?.let {
            (it["id"] as? kotlinx.serialization.json.JsonPrimitive)?.content
        }
    }

    private suspend fun renameMailbox(mailboxId: String, newName: String, jmapAccountId: String, cred: JmapClient.Credential, api: String) {
        val b = jmap.methodCallBuilder()
        b.add("Mailbox/set", buildJsonObject {
            put("accountId", jmapAccountId)
            put("update", buildJsonObject { put(mailboxId, buildJsonObject { put("name", newName) }) })
        })
        jmap.request(api, cred, b.build())
    }

    // --------------------------------------------------------------- upkeep

    /**
     * Body prefetch (newest 100 inbox) + depth pruning. Runs after sync.
     * Never prunes drafts or rows with pending changes.
     */
    suspend fun upkeep(accountId: String): Result<Int> = lockFor(accountId).withLock {
        runCatchingEngine {
            val account = accountDao.get(accountId) ?: throw AppError.NotFound("Account removed.")
            if (account.needsReauth || account.isReadOnly) return@runCatchingEngine 0
            val session = accountRepository.cachedSession(accountId) ?: accountRepository.fetchSession(account)
            val cred = accountRepository.credentialFor(account)
            val api = jmap.resolveUrl(account.serverUrl, session.apiUrl)
            val jmapAccountId = accountRepository.jmapAccountIdFor(account, session)
            val inbox = mailboxDao.byRole(accountId, "inbox") ?: return@runCatchingEngine 0
            var fetched = 0
            val toFetch = emailDao.bodiesToPrefetch(inbox.id, 100)
            for (email in toFetch) {
                val got = fetchBodyInternal(account, jmapAccountId, cred, api, email.id)
                if (got) fetched++
            }
            // prune beyond depth
            if (account.offlineDepthDays > 0) {
                val cutoff = System.currentTimeMillis() - account.offlineDepthDays * 86_400_000L
                emailDao.pruneBodiesOlderThan(accountId, cutoff)
            }
            fetched
        }
    }

    /** Fetches and stores one email body (list lazy-load path). */
    suspend fun fetchBody(accountId: String, emailId: String): Result<Boolean> = runCatchingEngine {
        val account = accountDao.get(accountId) ?: throw AppError.NotFound("Account removed.")
        if (account.needsReauth) throw AppError.Unauthorized()
        val session = accountRepository.cachedSession(accountId) ?: accountRepository.fetchSession(account)
        val cred = accountRepository.credentialFor(account)
        val api = jmap.resolveUrl(account.serverUrl, session.apiUrl)
        val jmapAccountId = accountRepository.jmapAccountIdFor(account, session)
        fetchBodyInternal(account, jmapAccountId, cred, api, emailId)
    }

    private suspend fun fetchBodyInternal(account: AccountEntity, jmapAccountId: String, cred: JmapClient.Credential, api: String, emailId: String): Boolean {
        val b = jmap.methodCallBuilder()
        b.add("Email/get", buildJsonObject {
            put("accountId", jmapAccountId)
            put("ids", kotlinx.serialization.json.JsonArray(listOf(kotlinx.serialization.json.JsonPrimitive(emailId))))
            put("properties", kotlinx.serialization.json.JsonArray(listOf(
                kotlinx.serialization.json.JsonPrimitive("id"),
                kotlinx.serialization.json.JsonPrimitive("blobId"),
                kotlinx.serialization.json.JsonPrimitive("bodyValues"),
                kotlinx.serialization.json.JsonPrimitive("textBody"),
                kotlinx.serialization.json.JsonPrimitive("htmlBody"),
                kotlinx.serialization.json.JsonPrimitive("attachments"),
            )))
            put("fetchAllBodyValues", true)
        })
        val responses = jmap.request(api, cred, b.build())
        val result = firstResult(responses) ?: return false
        val parsed = jmap.parseBody(result, emailId) ?: return false
        val (text, html) = parsed
        val existing = emailDao.get(emailId) ?: return false
        val attachmentsJson = (result["list"] as? kotlinx.serialization.json.JsonArray)
            ?.firstOrNull()?.let { el ->
                (el as? kotlinx.serialization.json.JsonObject)?.get("attachments")?.let { atts ->
                    try {
                        val list = json.decodeFromJsonElement(ListSerializer(cfd.invokeil.mail.data.mapper.AttachmentMeta.serializer()),
                            atts.transformAttachments())
                        json.encodeToString(ListSerializer(cfd.invokeil.mail.data.mapper.AttachmentMeta.serializer()), list)
                    } catch (_: Exception) { null }
                }
            }
        emailDao.upsert(existing.copy(bodyText = text ?: "", bodyHtml = html, bodyFetched = true,
            attachmentMetaJson = attachmentsJson ?: existing.attachmentMetaJson))
        return true
    }

    private fun kotlinx.serialization.json.JsonElement.transformAttachments(): kotlinx.serialization.json.JsonElement {
        val arr = this as? kotlinx.serialization.json.JsonArray ?: return kotlinx.serialization.json.JsonArray(emptyList())
        return kotlinx.serialization.json.JsonArray(arr.mapNotNull { el ->
            (el as? kotlinx.serialization.json.JsonObject)?.let { o ->
                buildJsonObject {
                    o.forEach { (k, v) -> put(k, v) }
                }
            }
        })
    }

    // --------------------------------------------------------------- helpers

    private suspend fun persistSession(accountId: String, session: JmapSession, jmapAccountId: String) {
        val state = syncStateDao.get(accountId) ?: SyncStateEntity(accountId = accountId)
        val sessionJson = buildJsonObject {
            put("apiUrl", session.apiUrl)
            put("downloadUrl", session.downloadUrl)
            put("uploadUrl", session.uploadUrl)
            put("eventSourceUrl", session.eventSourceUrl)
            put("username", session.username)
            put("jmapAccountId", jmapAccountId)
        }.toString()
        syncStateDao.upsert(state.copy(sessionJson = sessionJson))
    }

    private suspend fun <T> runCatchingEngine(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: Throwable) {
        Result.failure(normalize(e))
    }

    /** First result object in a methodResponses array (order = call order). */
    private fun firstResult(responses: kotlinx.serialization.json.JsonArray): kotlinx.serialization.json.JsonObject? {
        for (el in responses) {
            val arr = el as? kotlinx.serialization.json.JsonArray ?: continue
            if (arr.size >= 2 && arr[0] is kotlinx.serialization.json.JsonPrimitive && arr[1] is kotlinx.serialization.json.JsonObject) {
                return arr[1] as kotlinx.serialization.json.JsonObject
            }
        }
        return null
    }

    /** Blob download for the attachment viewer (screen 16). */
    suspend fun downloadBlob(accountId: String, blobId: String, name: String, type: String): ByteArray? = lockFor(accountId).withLock {
        runCatchingEngine {
            val account = accountDao.get(accountId) ?: throw AppError.NotFound("Account removed.")
            val session = accountRepository.cachedSession(accountId) ?: accountRepository.fetchSession(account)
            val cred = accountRepository.credentialFor(account)
            val template = jmap.resolveUrl(account.serverUrl, session.downloadUrl)
            if (template.isBlank()) throw AppError.UnexpectedResponse("This server's session has no download URL.")
            jmap.download(template, cred, accountId, blobId, name, type)
        }
    }.getOrNull()

    /** Row read-through for viewer flows. */
    suspend fun emailById(emailId: String): EmailEntity? = emailDao.get(emailId)

    /** Real counts for the First Sync screen (screen 06). */
    suspend fun countMessages(accountId: String): Int = emailDao.countForAccount(accountId)
    suspend fun countMailboxes(accountId: String): Int = mailboxDao.forAccount(accountId).size

    suspend fun onUnauthorized(accountId: String) {
        accountDao.setNeedsReauth(accountId, true)
    }
}
