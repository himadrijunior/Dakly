package cfd.invokeil.mail.core.common

/** Normalizes a user-typed server URL (screen 03). */
object UrlNormalizer {
    data class Result(val url: String, val error: String?)

    fun normalize(input: String): Result {
        var s = input.trim()
        if (s.isBlank()) return Result("", "Enter your server address.")
        if (!s.startsWith("http://") && !s.startsWith("https://")) s = "https://$s"
        s = s.substringBefore('?').substringBefore('#')
        val m = Regex("""^(https?)://([^/]+)(/.*)?$""").find(s) ?: return Result("", "That doesn't look like a server address.")
        val host = m.groupValues[2].trimEnd('/')
        val scheme = m.groupValues[1]
        val url = "$scheme://$host"
        val hostName = host.substringBefore(':').lowercase()
        val isLoopback = hostName == "localhost" || hostName == "127.0.0.1" || hostName == "::1"
        if (scheme == "http" && !isLoopback) {
            return Result(url, "http:// is only allowed for localhost testing. Use https:// (port 443).")
        }
        return Result(url, null)
    }

    fun isLoopback(url: String): Boolean {
        val h = url.substringAfter("//").substringBefore(':').substringBefore('/').lowercase()
        return h == "localhost" || h == "127.0.0.1" || h == "::1"
    }
}
