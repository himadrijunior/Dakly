package cfd.invokeil.mail.data.repository

import cfd.invokeil.mail.core.common.AppError
import cfd.invokeil.mail.core.common.normalize
import cfd.invokeil.mail.data.local.AccountDao
import cfd.invokeil.mail.data.local.IdentityDao
import cfd.invokeil.mail.data.local.IdentityEntity
import cfd.invokeil.mail.data.local.MailboxDao
import cfd.invokeil.mail.data.local.SyncStateDao
import cfd.invokeil.mail.data.remote.jmap.JmapClient
import cfd.invokeil.mail.data.remote.jmap.IdentityDto
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject
import javax.inject.Singleton

/** Identities + signatures via JMAP Identity/get|set (screens 10/18). */
@Singleton
class IdentityRepository @Inject constructor(
    private val accountDao: AccountDao,
    private val identityDao: IdentityDao,
    private val mailboxDao: MailboxDao,
    private val syncStateDao: SyncStateDao,
    private val accountRepository: AccountRepository,
    private val jmap: JmapClient,
) {
    fun observeForAccount(accountId: String): Flow<List<IdentityEntity>> = identityDao.observeForAccount(accountId)

    /** Identity/get bootstrap (called during first sync / refresh). */
    suspend fun refresh(accountId: String): Result<Unit> = try {
        val account = accountDao.get(accountId) ?: throw AppError.NotFound("Account removed.")
        if (account.needsReauth) throw AppError.Unauthorized()
        val session = accountRepository.cachedSession(accountId) ?: accountRepository.fetchSession(account)
        val cred = accountRepository.credentialFor(account)
        val api = jmap.resolveUrl(account.serverUrl, session.apiUrl)
        val jmapAccountId = accountRepository.jmapAccountIdFor(account, session)
        val b = jmap.methodCallBuilder()
        val (id, _) = b.add("Identity/get", buildJsonObject {
            put("accountId", jmapAccountId)
            put("ids", null as String?)
        })
        val responses = jmap.request(api, cred, b.build(), listOf(JmapClient.USING, JmapClient.USING_MAIL))
        val result = jmap.responseFor(responses, id)
        val list = (result["list"] as? JsonArray) ?: JsonArray(emptyList())
        val dtos = list.mapNotNull { el ->
            try { Http_json.decodeFromJsonElement(IdentityDto.serializer(), el) } catch (_: Exception) { null }
        }
        val entities = dtos.map { cfd.invokeil.mail.data.mapper.Mappers.identity(it, accountId) }
        // preserve local default across refresh
        val previousDefault = identityDao.forAccount(accountId).firstOrNull { it.isDefault }?.id
        identityDao.upsertAll(entities.map { e -> e.copy(isDefault = e.id == previousDefault ?: entities.firstOrNull()?.id) })
        if (previousDefault == null) entities.firstOrNull()?.let { identityDao.setDefault(accountId, it.id) }
        Result.success(Unit)
    } catch (t: Throwable) {
        Result.failure(normalize(t))
    }

    private val Http_json get() = cfd.invokeil.mail.core.network.Http.json

    suspend fun setDefault(accountId: String, identityId: String) {
        identityDao.setDefault(accountId, identityId)
    }

    /** Identity/set update: display name + text signature (server allows it). */
    suspend fun updateIdentity(accountId: String, identityId: String, name: String?, textSignature: String?): Result<Unit> = try {
        identityDao.updateLocal(identityId, name, textSignature)
        val account = accountDao.get(accountId) ?: throw AppError.NotFound("Account removed.")
        val session = accountRepository.cachedSession(accountId) ?: accountRepository.fetchSession(account)
        val cred = accountRepository.credentialFor(account)
        val api = jmap.resolveUrl(account.serverUrl, session.apiUrl)
        val jmapAccountId = accountRepository.jmapAccountIdFor(account, session)
        val b = jmap.methodCallBuilder()
        b.add("Identity/set", buildJsonObject {
            put("accountId", jmapAccountId)
            put("update", buildJsonObject {
                put(identityId, buildJsonObject {
                    if (name != null) put("name", name)
                    if (textSignature != null) put("textSignature", textSignature)
                })
            })
        })
        jmap.request(api, cred, b.build(), listOf(JmapClient.USING, JmapClient.USING_MAIL))
        Result.success(Unit)
    } catch (t: Throwable) {
        Result.failure(normalize(t))
    }

    suspend fun defaultFor(accountId: String): IdentityEntity? =
        identityDao.forAccount(accountId).firstOrNull { it.isDefault }
            ?: identityDao.forAccount(accountId).firstOrNull()
}
