package cfd.invokeil.mail.data.repository

import cfd.invokeil.mail.core.common.AppError
import cfd.invokeil.mail.core.common.normalize
import cfd.invokeil.mail.core.security.SecretStore
import cfd.invokeil.mail.data.local.AccountDao
import cfd.invokeil.mail.data.remote.rest.MailflareRest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Signed-in devices (screen 21). GET /api/devices may be session-only
 * upstream (VERIFY 3) — 401/403 degrades to the honest "manage on your
 * server" state; the list is never faked.
 */
@Singleton
class DevicesRepository @Inject constructor(
    private val accountDao: AccountDao,
    private val rest: MailflareRest,
    private val secretStore: SecretStore,
) {
    sealed class DevicesState {
        data class Available(val devices: List<MailflareRest.DeviceEntry>) : DevicesState()
        object SessionOnly : DevicesState()  // endpoint not usable with a device key
        object NotSignedIn : DevicesState()
        data class Error(val message: String) : DevicesState()
    }

    suspend fun list(accountId: String): DevicesState {
        val account = accountDao.get(accountId) ?: return DevicesState.NotSignedIn
        val key = when (account.authKind) {
            cfd.invokeil.mail.data.local.AuthKind.DEVICE_KEY, cfd.invokeil.mail.data.local.AuthKind.IMPORTED_KEY ->
                secretStore.get(accountId, account.keyAlias)
            else -> null
        } ?: return DevicesState.SessionOnly
        return try {
            val devices = rest.listDevices(account.serverUrl, key)
                ?: return DevicesState.SessionOnly
            DevicesState.Available(devices)
        } catch (t: Throwable) {
            when (normalize(t)) {
                is AppError.Unauthorized -> DevicesState.SessionOnly
                else -> DevicesState.Error(normalize(t).detail)
            }
        }
    }

    suspend fun revoke(accountId: String, deviceId: String): Result<Unit> {
        val account = accountDao.get(accountId) ?: return Result.failure(AppError.NotFound("Account removed."))
        val key = secretStore.get(accountId, account.keyAlias)
            ?: return Result.failure(AppError.Unauthorized("This device can't manage sessions."))
        return try {
            rest.revokeDevice(account.serverUrl, key, deviceId)
            Result.success(Unit)
        } catch (t: Throwable) {
            Result.failure(normalize(t))
        }
    }
}
