package cfd.invokeil.mail.core.common

/**
 * App-wide error model (plan §6.4). UI never shows raw codes — these map to
 * plain-language strings at the presentation edge. Extends Exception so it
 * can be thrown/caught like any failure and flow through Result/coroutines.
 */
sealed class AppError(open val detail: String) : Exception(detail) {
    data class Offline(override val detail: String = "You're offline.") : AppError(detail)

    /** Device key rejected (password/2FA changed or key revoked) → re-auth flow (screen 22). */
    data class Unauthorized(override val detail: String = "Sign-in expired.") : AppError(detail)

    data class RateLimited(override val detail: String = "Too many attempts. Please wait.") : AppError(detail)

    data class CloudflareBlocked(override val detail: String) : AppError(detail)

    data class Server(override val detail: String) : AppError(detail)

    data class JmapProblem(val type: String, override val detail: String) : AppError(detail)

    /** cannotCalculateChanges / expired state — sync falls back to window mode. */
    data class CannotCalculateChanges(override val detail: String) : AppError(detail)

    data class StateExpired(override val detail: String) : AppError(detail)

    data class Validation(override val detail: String) : AppError(detail)

    data class NotFound(override val detail: String = "Not found.") : AppError(detail)

    data class UnexpectedResponse(override val detail: String) : AppError(detail)

    data class Unknown(override val detail: String) : AppError(detail)
}

class HttpCodeException(val code: Int, message: String) : Exception(message)

/** Runs a suspend block, converting throwables into [AppError]. */
suspend fun <T> suspendCatching(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (ce: HttpCodeException) {
    Result.failure(mapHttpCode(ce.code, ce.message ?: "", ce))
} catch (e: Exception) {
    Result.failure(normalize(e))
}

fun mapHttpCode(code: Int, body: String, e: Exception): AppError = when (code) {
    401 -> AppError.Unauthorized("Your sign-in expired or was revoked on the server.")
    403 -> AppError.Server("The server refused this action (403).")
    429 -> AppError.RateLimited()
    404 -> AppError.NotFound("The server doesn't have this.")
    400, 409, 422 -> AppError.Validation(prettifyBody(body))
    else -> AppError.Server(prettifyBody(body).ifBlank { "Server error (HTTP $code)." })
}

fun normalize(e: Throwable): AppError = when (e) {
    is AppError -> e
    is HttpCodeException -> mapHttpCode(e.code, e.message ?: "", e)
    is java.net.UnknownHostException -> AppError.Offline("Can't reach the server. Check your connection or the address.")
    is java.net.ConnectException -> AppError.Offline("Can't connect to the server.")
    is java.net.SocketTimeoutException -> AppError.Offline("The server took too long to respond.")
    is javax.net.ssl.SSLException -> AppError.Server("Secure connection failed.")
    else -> AppError.Unknown(e.message ?: "Something went wrong.")
}

fun prettifyBody(body: String): String {
    if (body.isBlank()) return ""
    val detailMatch = Regex("""(?i)"(?:detail|message|error)"\s*:\s*"([^"]{0,200})"""").find(body)
    if (detailMatch != null) return detailMatch.groupValues[1]
    if (body.contains('<')) return ""
    return body.take(200).trim()
}
