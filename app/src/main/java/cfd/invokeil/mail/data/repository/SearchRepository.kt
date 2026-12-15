package cfd.invokeil.mail.data.repository

import cfd.invokeil.mail.core.common.AppError
import cfd.invokeil.mail.core.common.normalize
import cfd.invokeil.mail.data.local.AccountDao
import cfd.invokeil.mail.data.local.EmailDao
import cfd.invokeil.mail.data.local.EmailEntity
import cfd.invokeil.mail.data.remote.jmap.JmapClient
import cfd.invokeil.mail.domain.SearchFilter
import cfd.invokeil.mail.domain.SearchQueryParser
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Local-first search (flow 5): instant FTS results from the offline cache,
 * then optional server Email/query merge beyond cache — one list, deduped by
 * id, no "server results" ghetto.
 */
@Singleton
class SearchRepository @Inject constructor(
    private val emailDao: EmailDao,
    private val accountDao: AccountDao,
    private val accountRepository: AccountRepository,
    private val jmap: JmapClient,
) {
    /** Local FTS results (instant, offline). */
    suspend fun searchLocal(accountId: String, filter: SearchFilter, limit: Int = 100): List<EmailEntity> {
        val ftsQuery = SearchQueryParser.toFtsQuery(filter, extraTerms = buildList {
            filter.from?.let { add(it) }
            filter.to?.let { add(it) }
        })
        val ids = if (ftsQuery != null) {
            emailDao.ftsSearch(sanitizeFts(ftsQuery), limit * 2)
        } else {
            // No text: fall back to recent mail, filters applied in memory.
            emailDao.newestForAccount(accountId, limit * 2).map { it.id }
        }
        // Room expands `IN (:ids)` literally; an empty list is invalid SQL (SQLiteException).
        if (ids.isEmpty()) return emptyList()
        val rows = emailDao.byIds(ids)
        return applyFilters(rows, filter).take(limit)
    }

    private fun sanitizeFts(q: String): String = q

    private fun applyFilters(rows: List<EmailEntity>, filter: SearchFilter): List<EmailEntity> {
        var out = rows
        if (filter.unreadOnly) out = out.filter { !it.seen }
        if (filter.flaggedOnly) out = out.filter { it.flagged }
        if (filter.hasAttachment) out = out.filter { it.hasAttachment }
        filter.after?.let { iso ->
            val at = parseDateStart(iso) ?: return@let
            out = out.filter { it.receivedAt >= at }
        }
        filter.before?.let { iso ->
            val at = parseDateEnd(iso) ?: return@let
            out = out.filter { it.receivedAt <= at }
        }
        if (!filter.text.isBlank()) {
            val needle = filter.text.lowercase()
            out = out.filter {
                it.subject.lowercase().contains(needle) ||
                    it.preview.lowercase().contains(needle) ||
                    (it.fromName ?: "").lowercase().contains(needle) ||
                    (it.fromEmail ?: "").lowercase().contains(needle)
            }
        }
        return out
    }

    private fun parseDateStart(iso: String): Long? = try {
        java.time.LocalDate.parse(iso).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    } catch (_: Exception) { null }

    private fun parseDateEnd(iso: String): Long? = try {
        java.time.LocalDate.parse(iso).plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() - 1
    } catch (_: Exception) { null }

    /**
     * Server search via Email/query (JMAP baseline; merge beyond local cache).
     * Feature-detected: errors surface honestly, local results still shown.
     */
    suspend fun searchServer(accountId: String, filter: SearchFilter, limit: Int = 50): Result<List<EmailEntity>> {
        return try {
        val account = accountDao.get(accountId) ?: throw AppError.NotFound("Account removed.")
        if (account.needsReauth) throw AppError.Unauthorized()
        val session = accountRepository.cachedSession(accountId) ?: accountRepository.fetchSession(account)
        val cred = accountRepository.credentialFor(account)
        val api = jmap.resolveUrl(account.serverUrl, session.apiUrl)
        val jmapAccountId = accountRepository.jmapAccountIdFor(account, session)

        val jmapFilter = buildJsonObject {
            if (filter.text.isNotBlank() || filter.from != null || filter.to != null) {
                // Combine text fields as a simple AND text match where supported.
                val terms = mutableListOf<String>()
                filter.text.split(" ").filter { it.isNotBlank() }.forEach { terms.add(it) }
                filter.from?.let { terms.add(it) }
                filter.to?.let { terms.add(it) }
                if (terms.isNotEmpty()) put("text", terms.joinToString(" "))
            }
            if (filter.unreadOnly) put("hasKeyword", "\$seen")
            if (filter.hasAttachment) put("hasAttachment", true)
            filter.after?.let { parseDateStart(it)?.let { ms -> put("after", isoInstant(ms)) } }
            filter.before?.let { parseDateEnd(it)?.let { ms -> put("before", isoInstant(ms)) } }
        }
        val b = jmap.methodCallBuilder()
        val (queryId, _) = b.add("Email/query", buildJsonObject {
            put("accountId", jmapAccountId)
            put("filter", jmapFilter)
            put("sort", JsonArray(listOf(buildJsonObject { put("property", "receivedAt"); put("isAscending", false) })))
            put("position", 0)
            put("limit", limit)
        })
        val responses = jmap.request(api, cred, b.build())
        val q = jmap.responseFor(responses, queryId)
        val ids = (q["ids"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content } ?: emptyList()
        if (ids.isEmpty()) return Result.success(emptyList())
        val b2 = jmap.methodCallBuilder()
        b2.add("Email/get", buildJsonObject {
            put("accountId", jmapAccountId)
            put("ids", JsonArray(ids.map { JsonPrimitive(it) }))
            put("properties", JsonArray(JmapClient.LIST_PROPS.map { JsonPrimitive(it) }))
        })
        val r2 = jmap.request(api, cred, b2.build())
        val listResult = ((r2.firstOrNull() as? JsonArray)?.get(1) as? kotlinx.serialization.json.JsonObject)
            ?: return Result.success(emptyList())
        val dtos = jmap.parseEmailList(listResult)
        Result.success(dtos.map { cfd.invokeil.mail.data.mapper.Mappers.email(it, accountId) })
        } catch (t: Throwable) {
            Result.failure(normalize(t))
        }
    }

    private fun isoInstant(ms: Long): String =
        java.time.Instant.ofEpochMilli(ms).toString()

    /** Merge local + server lists deduped by id (server ids win for freshness). */
    suspend fun merge(local: List<EmailEntity>, server: List<EmailEntity>): List<EmailEntity> {
        val byId = local.associateBy { it.id }.toMutableMap()
        server.forEach { byId[it.id] = it }
        return byId.values.sortedByDescending { it.receivedAt }
    }
}
