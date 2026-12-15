package cfd.invokeil.mail.core.network

import cfd.invokeil.mail.core.common.AppError
import cfd.invokeil.mail.core.common.HttpCodeException
import cfd.invokeil.mail.core.common.normalize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.util.concurrent.TimeUnit

/** App User-Agent — honest client identification so self-hosters can allow it in WAF rules. */
object DaklyUserAgent {
    fun build(): String =
        "Dakly/1.0 (Android; mail client for Mailflare; product of Invokeil Tech; +https://github.com/invokeil)"
}

/**
 * Shared HTTP plumbing: OkHttp client, JSON, Cloudflare-challenge detection.
 * All remote calls funnel through [Http.execute] so the CF guard is universal.
 */
class Http(
    private val client: OkHttpClient = defaultClient(),
) {
    companion object {
        val json: Json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            isLenient = true
            coerceInputValues = true
        }

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .addInterceptor { chain -> chain.proceed(withUa(chain.request())) }
            .build()

        private fun withUa(req: Request): Request =
            req.newBuilder().header("User-Agent", DaklyUserAgent.build()).build()
    }

    val ok: OkHttpClient get() = client

    /**
     * Executes a request; returns the successful [Response] with body text, or throws.
     * Cloudflare bot-challenge pages (403 + cf-mitigated / "Just a moment…") are
     * detected on ANY API call and surfaced as [AppError.CloudflareBlocked].
     *
     * All blocking socket I/O is confined to Dispatchers.IO — the caller's dispatcher
     * (Main on UI paths, Default in workers) never performs network I/O.
     */
    suspend fun execute(request: Request): String = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { resp ->
            if (resp.code == 403) {
                val body = resp.body?.string().orEmpty()
                if (isCloudflareChallenge(resp, body)) {
                    throw AppError.CloudflareBlocked(
                        "Your server's Cloudflare protection is blocking the Dakly app. " +
                            "See Settings → About or the README for the exact WAF exception to add."
                    )
                }
            }
            if (!resp.isSuccessful) {
                val errBody = try { resp.body?.string().orEmpty() } catch (_: Exception) { "" }
                throw HttpCodeException(resp.code, errBody)
            }
            resp.body?.string() ?: ""
        }
    }

    private fun isCloudflareChallenge(resp: Response, body: String): Boolean {
        val header = resp.header("cf-mitigated")
        if (header?.equals("challenge", ignoreCase = true) == true) return true
        if (resp.header("server")?.equals("cloudflare", ignoreCase = true) == true &&
            body.contains("Just a moment") && body.contains("challenges.cloudflare.com")) return true
        return false
    }

    suspend fun <T> safe(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (t: Throwable) {
        Result.failure(normalize(t))
    }
}
