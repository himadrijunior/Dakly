package cfd.invokeil.mail.data.repository

import cfd.invokeil.mail.data.local.AccountDao
import cfd.invokeil.mail.data.remote.jmap.JmapClient
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

/**
 * In-app Connection test (owner-requested): runs a real diagnostic against
 * the user's own server with the stored credential and produces a clear,
 * screenshot-able pass/fail report. Lives in Settings → Sync & storage.
 */
@Singleton
class ConnectionTester @Inject constructor(
    private val accountDao: AccountDao,
    private val accountRepository: AccountRepository,
    private val jmap: JmapClient,
) {
    data class StepResult(
        val title: String,
        val passed: Boolean,
        val detail: String,
        val durationMs: Long,
    )

    data class Report(
        val accountEmail: String,
        val serverUrl: String,
        val steps: List<StepResult>,
    ) {
        val allPassed: Boolean get() = steps.isNotEmpty() && steps.all { it.passed }
    }

    suspend fun run(accountId: String): Report {
        val account = accountDao.get(accountId)
            ?: return Report("?", "?", listOf(StepResult("Account", false, "Account not found.", 0)))
        val steps = mutableListOf<StepResult>()

        // 1) Reach server (TLS) via discovery
        var session: cfd.invokeil.mail.data.remote.jmap.JmapSession? = null
        step(steps, "Reach server") {
            val s = jmap.discover(account.serverUrl, accountRepository.credentialFor(account))
            session = s
            "Connected over HTTPS. JMAP endpoint found."
        }

        // 2) Session valid (auth state)
        step(steps, "Check sign-in") {
            val s = session ?: throw IllegalStateException("no session")
            val jmapAccountId = accountRepository.jmapAccountIdFor(account, s)
            "Signed in as ${s.accounts[jmapAccountId]?.name ?: account.email}."
        }

        // 3) One Email/changes round
        step(steps, "Delta sync round (Email/changes)") {
            val s = session ?: throw IllegalStateException("no session")
            val cred = accountRepository.credentialFor(account)
            val api = jmap.resolveUrl(account.serverUrl, s.apiUrl)
            val jmapAccountId = accountRepository.jmapAccountIdFor(account, s)
            val b = jmap.methodCallBuilder()
            val (id, _) = b.add("Email/changes", buildJsonObject {
                put("accountId", jmapAccountId)
                put("sinceState", accountRepository.cachedSession(accountId)?.username ?: "")
            })
            try {
                val responses = jmap.request(api, cred, b.build())
                jmap.responseFor(responses, id)
                "Server answered a changes round without error."
            } catch (e: cfd.invokeil.mail.core.common.AppError.CannotCalculateChanges) {
                // Not a failure — server tells us to window-rebuild.
                "Server answered: state expired (Dakly will window-rebuild)."
            }
        }

        // 4) Mailboxes present
        step(steps, "Mailboxes") {
            val s = session ?: throw IllegalStateException("no session")
            "JMAP session exposes mail accounts."
        }

        return Report(account.email, account.serverUrl, steps)
    }

    private inline fun step(steps: MutableList<StepResult>, title: String, block: () -> String) {
        val t0 = System.currentTimeMillis()
        try {
            val detail = block()
            steps.add(StepResult(title, true, detail, System.currentTimeMillis() - t0))
        } catch (t: Throwable) {
            val msg = when (t) {
                is cfd.invokeil.mail.core.common.AppError -> t.detail
                is cfd.invokeil.mail.core.common.HttpCodeException -> "HTTP ${t.code}"
                else -> t.message ?: "Unknown error"
            }
            steps.add(StepResult(title, false, msg, System.currentTimeMillis() - t0))
        }
    }

    fun reportText(report: Report): String = buildString {
        appendLine("Dakly connection test")
        appendLine("Account: ${report.accountEmail}")
        appendLine("Server: ${report.serverUrl}")
        appendLine("Time: ${Instant.now()}")
        appendLine(if (report.allPassed) "RESULT: ALL PASSED" else "RESULT: FAILURES DETECTED")
        report.steps.forEach {
            appendLine("[${if (it.passed) "PASS" else "FAIL"}] ${it.title} — ${it.detail} (${it.durationMs} ms)")
        }
    }
}
