package cfd.invokeil.mail.data.repository

import cfd.invokeil.mail.core.common.AppError
import cfd.invokeil.mail.core.common.UrlNormalizer
import cfd.invokeil.mail.core.security.SecretStore
import cfd.invokeil.mail.data.local.AccountDao
import cfd.invokeil.mail.data.local.AccountEntity
import cfd.invokeil.mail.data.local.AuthKind
import cfd.invokeil.mail.data.local.SyncStateDao
import cfd.invokeil.mail.data.local.SyncStateEntity
import cfd.invokeil.mail.data.remote.jmap.JmapClient
import cfd.invokeil.mail.data.remote.jmap.JmapSession
import cfd.invokeil.mail.data.remote.rest.MailflareRest
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import cfd.invokeil.mail.core.network.Http
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Account lifecycle: sign-in (password → device key, MFA union, app-password,
 * imported key), session fetch + cache, zero-access detection, re-auth, sign-out,
 * multi-account. Credentials ONLY ever live in SecretStore (Tink+Keystore);
 * the password is never stored.
 */
@Singleton
class AccountRepository @Inject constructor(
    private val accountDao: AccountDao,
    private val syncStateDao: SyncStateDao,
    private val rest: MailflareRest,
    private val jmap: JmapClient,
    private val secretStore: SecretStore,
    private val mailboxDao: cfd.invokeil.mail.data.local.MailboxDao,
    private val emailDao: cfd.invokeil.mail.data.local.EmailDao,
    private val threadDao: cfd.invokeil.mail.data.local.ThreadDao,
    private val outboxDao: cfd.invokeil.mail.data.local.OutboxDao,
    private val pendingActionDao: cfd.invokeil.mail.data.local.PendingActionDao,
    private val identityDao: cfd.invokeil.mail.data.local.IdentityDao,
) {
    private val json: Json = Http.json

    // ---------------------------------------------------------------- session

    /** Cached session per account (apiUrl etc.), refreshed on auth/sync. */
    private val sessionCache = mutableMapOf<String, JmapSession>()

    fun credentialFor(account: AccountEntity): JmapClient.Credential {
        // SecretStore failures (Keystore loss, Tink init) surface as honest
        // Unauthorized → screens route to re-auth instead of crashing.
        val secret = try { secretStore.get(account.accountId, account.keyAlias) } catch (t: Throwable) { null }
            ?: throw AppError.Unauthorized("This device's sign-in data is missing. Please sign in again.")
        return when (account.authKind) {
            AuthKind.DEVICE_KEY, AuthKind.IMPORTED_KEY -> JmapClient.Credential.Bearer(secret)
            AuthKind.APP_PASSWORD -> {
                val username = runCatching {
                    json.decodeFromString(
                        MapSerializer(String.serializer(), String.serializer()), account.capabilitiesJson
                    )["basicUser"]
                }.getOrNull() ?: account.email
                JmapClient.Credential.Basic(username, secret)
            }
        }
    }

    suspend fun fetchSession(account: AccountEntity): JmapSession {
        val session = jmap.discover(account.serverUrl, credentialFor(account))
        sessionCache[account.accountId] = session
        return session
    }

    fun cachedSession(accountId: String): JmapSession? = sessionCache[accountId]

    /** Mailflare JMAP account id for this Mailflare login (primary mail account). */
    fun jmapAccountIdFor(account: AccountEntity, session: JmapSession): String {
        session.primaryAccounts["urn:ietf:params:jmap:mail"]?.let { return it }
        // Fall back to the first personal account.
        return session.accounts.entries.firstOrNull { it.value.isPersonal != false }?.key
            ?: session.accounts.keys.firstOrNull()
            ?: throw AppError.UnexpectedResponse("The server has no mail account for this sign-in.")
    }

    // -------------------------------------------------------------- sign-in

    sealed class SignInOutcome {
        data class Authenticated(val account: AccountEntity) : SignInOutcome()
        data class NeedsMfa(val challengeToken: String) : SignInOutcome()
        data class ZeroAccess(val account: AccountEntity) : SignInOutcome()
    }

    /** Screen 04: email + password → POST /api/auth/device. */
    suspend fun signInPassword(
        serverUrl: String,
        email: String,
        password: String,
        deviceName: String,
    ): SignInOutcome {
        val normalized = UrlNormalizer.normalize(serverUrl).let {
            if (it.error != null) throw AppError.Validation(it.error)
            it.url
        }
        when (val r = rest.signInWithPassword(normalized, email, password, deviceName)) {
            is MailflareRest.DeviceAuthResult.MfaRequired ->
                return SignInOutcome.NeedsMfa(r.challengeToken)
            is MailflareRest.DeviceAuthResult.Success -> {
                // Validate the key is a live JMAP credential + detect zero-access.
                val session = jmap.discover(normalized, JmapClient.Credential.Bearer(r.deviceKey))
                val jmapAccountId = jmapAccountIdForAccountOnly(session)
                val isReadOnly = session.accounts[jmapAccountId]?.isReadOnly == true
                val account = persistAccount(
                    serverUrl = normalized,
                    email = email,
                    displayName = session.accounts[jmapAccountId]?.name ?: email,
                    jmapAccountId = jmapAccountId,
                    authKind = AuthKind.DEVICE_KEY,
                    secret = r.deviceKey,
                    isReadOnly = isReadOnly,
                )
                sessionCache[jmapAccountId] = session
                return if (isReadOnly) SignInOutcome.ZeroAccess(account) else SignInOutcome.Authenticated(account)
            }
        }
    }

    /** Screen 05: challengeToken + code → POST /api/auth/device (MFA completion). */
    suspend fun signInChallenge(
        serverUrl: String,
        challengeToken: String,
        code: String,
        deviceName: String,
        email: String?,
    ): SignInOutcome {
        val normalized = UrlNormalizer.normalize(serverUrl).let {
            if (it.error != null) throw AppError.Validation(it.error) else it.url
        }
        when (val r = rest.signInWithChallenge(normalized, challengeToken, code, deviceName)) {
            is MailflareRest.DeviceAuthResult.MfaRequired ->
                throw AppError.Validation("That code didn't work. Please try again.")
            is MailflareRest.DeviceAuthResult.Success -> {
                val session = jmap.discover(normalized, JmapClient.Credential.Bearer(r.deviceKey))
                val jmapAccountId = jmapAccountIdForAccountOnly(session)
                val isReadOnly = session.accounts[jmapAccountId]?.isReadOnly == true
                val account = persistAccount(
                    serverUrl = normalized,
                    email = email ?: session.username ?: jmapAccountId,
                    displayName = session.accounts[jmapAccountId]?.name ?: (email ?: ""),
                    jmapAccountId = jmapAccountId,
                    authKind = AuthKind.DEVICE_KEY,
                    secret = r.deviceKey,
                    isReadOnly = isReadOnly,
                )
                sessionCache[jmapAccountId] = session
                return if (isReadOnly) SignInOutcome.ZeroAccess(account) else SignInOutcome.Authenticated(account)
            }
        }
    }

    /** Advanced: app-password (HTTP Basic) sign-in — verified via JMAP discovery. */
    suspend fun signInAppPassword(serverUrl: String, username: String, password: String): SignInOutcome {
        val normalized = UrlNormalizer.normalize(serverUrl).let {
            if (it.error != null) throw AppError.Validation(it.error) else it.url
        }
        val session = jmap.discover(normalized, JmapClient.Credential.Basic(username, password))
        val jmapAccountId = jmapAccountIdForAccountOnly(session)
        val isReadOnly = session.accounts[jmapAccountId]?.isReadOnly == true
        val account = persistAccount(
            serverUrl = normalized,
            email = username,
            displayName = session.accounts[jmapAccountId]?.name ?: username,
            jmapAccountId = jmapAccountId,
            authKind = AuthKind.APP_PASSWORD,
            secret = password,
            isReadOnly = isReadOnly,
            extraCapabilities = mapOf("basicUser" to username),
        )
        sessionCache[jmapAccountId] = session
        return if (isReadOnly) SignInOutcome.ZeroAccess(account) else SignInOutcome.Authenticated(account)
    }

    /** Advanced: import an existing jmap-scoped API key. */
    suspend fun signInImportedKey(serverUrl: String, email: String, apiKey: String): SignInOutcome {
        val normalized = UrlNormalizer.normalize(serverUrl).let {
            if (it.error != null) throw AppError.Validation(it.error) else it.url
        }
        val session = jmap.discover(normalized, JmapClient.Credential.Bearer(apiKey))
        val jmapAccountId = jmapAccountIdForAccountOnly(session)
        val isReadOnly = session.accounts[jmapAccountId]?.isReadOnly == true
        val account = persistAccount(
            serverUrl = normalized,
            email = email,
            displayName = session.accounts[jmapAccountId]?.name ?: email,
            jmapAccountId = jmapAccountId,
            authKind = AuthKind.IMPORTED_KEY,
            secret = apiKey,
            isReadOnly = isReadOnly,
        )
        sessionCache[jmapAccountId] = session
        return if (isReadOnly) SignInOutcome.ZeroAccess(account) else SignInOutcome.Authenticated(account)
    }

    private fun jmapAccountIdForAccountOnly(session: JmapSession): String =
        session.primaryAccounts["urn:ietf:params:jmap:mail"]
            ?: session.accounts.entries.firstOrNull { it.value.isPersonal != false }?.key
            ?: session.accounts.keys.firstOrNull()
            ?: throw AppError.UnexpectedResponse("The server has no mail account for this sign-in.")

    private suspend fun persistAccount(
        serverUrl: String,
        email: String,
        displayName: String,
        jmapAccountId: String,
        authKind: AuthKind,
        secret: String,
        isReadOnly: Boolean,
        extraCapabilities: Map<String, String> = emptyMap(),
    ): AccountEntity {
        val alias = "cred_${UUID.randomUUID().toString().take(8)}"
        secretStore.put(jmapAccountId, alias, secret)
        val existing = accountDao.get(jmapAccountId)
        val account = AccountEntity(
            accountId = jmapAccountId,
            serverUrl = serverUrl,
            email = email,
            displayName = displayName,
            authKind = authKind,
            keyAlias = alias,
            needsReauth = false,
            isReadOnly = isReadOnly,
            capabilitiesJson = json.encodeToString(MapSerializer(String.serializer(), String.serializer()), extraCapabilities),
            createdAt = existing?.createdAt ?: System.currentTimeMillis(),
        )
        accountDao.upsert(account)
        if (syncStateDao.get(jmapAccountId) == null) {
            syncStateDao.upsert(SyncStateEntity(accountId = jmapAccountId))
        }
        return account
    }

    // ---------------------------------------------------------- observations

    fun observeAccounts(): Flow<List<AccountEntity>> = accountDao.observeAll()
    fun observeAccount(id: String): Flow<AccountEntity?> = accountDao.observe(id)
    suspend fun accounts(): List<AccountEntity> = accountDao.getAll()
    suspend fun account(id: String): AccountEntity? = accountDao.get(id)

    /** Start destination for MainActivity routing (splash decides in <100ms). */
    suspend fun startDestination(): StartDest {
        val all = accountDao.getAll()
        if (all.isEmpty()) return StartDest.NeedsOnboarding
        val needsReauth = all.any { it.needsReauth }
        return if (needsReauth) StartDest.NeedsReauth else StartDest.HasAccount
    }

    sealed class StartDest {
        data object NeedsOnboarding : StartDest()
        data object NeedsReauth : StartDest()
        data object HasAccount : StartDest()
    }

    // -------------------------------------------------------------- re-auth

    /**
     * Re-auth after device-key death (password/2FA change). Issues a NEW key;
     * queued actions are preserved (golden rule 4/flow 8).
     */
    suspend fun reauthenticate(account: AccountEntity, password: String, deviceName: String): SignInOutcome =
        signInPassword(account.serverUrl, account.email, password, deviceName)

    suspend fun markNeedsReauth(accountId: String) {
        accountDao.setNeedsReauth(accountId, true)
    }

    // -------------------------------------------------------------- sign-out

    /** Sign out; wipe=true also clears local Room data for the account. */
    suspend fun signOut(account: AccountEntity, wipeLocalData: Boolean) {
        if (account.authKind == AuthKind.DEVICE_KEY) {
            // Never let Keystore/Tink failures crash sign-out — wipe locally regardless.
            val key = try { secretStore.get(account.accountId, account.keyAlias) } catch (t: Throwable) { null }
            if (key != null) runCatching { rest.signOutDevice(account.serverUrl, key) }
        }
        runCatching { secretStore.removeAll(account.accountId) }
        sessionCache.remove(account.accountId)
        if (wipeLocalData) runCatching { wipeAllLocalData(account.accountId) }
        accountDao.delete(account.accountId)
        syncStateDao.delete(account.accountId)
    }

    /** Deletes ALL local Room mail data for an account (sign-out wipe choice). */
    suspend fun wipeAllLocalData(accountId: String) {
        emailDao.deleteAllFor(accountId)
        mailboxDao.deleteAllFor(accountId)
        threadDao.deleteAllFor(accountId)
        // deleteAbsent with an empty keep-list would render `NOT IN ()` — invalid SQL.
        identityDao.deleteAllFor(accountId)
        outboxDao.deleteAllFor(accountId)
        pendingActionDao.deleteAllFor(accountId)
        syncStateDao.delete(accountId)
    }

    /**
     * Server-setup probe (screen 03): anonymous discovery is enough to prove
     * this is a Mailflare/JMAP host. 401 also counts (endpoint exists).
     */
    suspend fun fetchSessionPreview(serverUrl: String): JmapSession {
        try {
            return jmap.discover(serverUrl, JmapClient.Credential.Bearer("probe"))
        } catch (e: AppError.Unauthorized) {
            throw e
        } catch (e: cfd.invokeil.mail.core.common.HttpCodeException) {
            if (e.code == 401 || e.code == 403) {
                // Endpoint exists and demands auth — this IS a JMAP server.
                throw AppError.Unauthorized("exists")
            }
            throw e
        }
    }

    /** Sets the offline-depth card choice (7 / 30 days, -1 = All). */
    suspend fun setDepth(accountId: String, depthDays: Int) {
        val account = accountDao.get(accountId) ?: return
        accountDao.upsert(account.copy(offlineDepthDays = depthDays))
    }
}
