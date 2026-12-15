package cfd.invokeil.mail.push

/**
 * Push transport seam (plan §10). v1 ships with NO Firebase anywhere: local
 * sync + foreground JMAP event source only. Phase 2 (play flavor) swaps in an
 * FCM transport without touching the UI or repositories.
 */
interface PushTransport {
    val isAvailable: Boolean
    suspend fun register(accountId: String)
    suspend fun unregister(accountId: String)
}

/** The v1 transport: honest no-op. Never promises push (golden rule 8). */
class NoPushTransport : PushTransport {
    override val isAvailable: Boolean = false
    override suspend fun register(accountId: String) = Unit
    override suspend fun unregister(accountId: String) = Unit
}
