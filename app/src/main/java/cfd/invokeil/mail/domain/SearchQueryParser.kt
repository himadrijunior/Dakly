package cfd.invokeil.mail.domain

/**
 * Search syntax parser (screen 11 hint; server-compatible filter model).
 * Grammar: tokens, quoted phrases, -exclusions, key:value filters:
 *   from:alice  to:bob  is:unread  is:flagged  has:attachment
 *   after:2026-01-31  before:2026-12-31  from:"Nina Patel"  free-text
 */
data class SearchFilter(
    val text: String = "",
    val from: String? = null,
    val to: String? = null,
    val unreadOnly: Boolean = false,
    val flaggedOnly: Boolean = false,
    val hasAttachment: Boolean = false,
    val after: String? = null,   // ISO date yyyy-MM-dd
    val before: String? = null,  // ISO date yyyy-MM-dd
) {
    val isBlank: Boolean get() = text.isBlank() && from == null && to == null &&
        !unreadOnly && !flaggedOnly && !hasAttachment && after == null && before == null

    /** Human chips for screen 12 active filters. */
    data class Chip(val key: String, val value: String)

    fun chips(): List<Chip> = buildList {
        from?.let { add(Chip("from", it)) }
        to?.let { add(Chip("to", it)) }
        if (unreadOnly) add(Chip("is", "unread"))
        if (flaggedOnly) add(Chip("is", "flagged"))
        if (hasAttachment) add(Chip("has", "attachment"))
        after?.let { add(Chip("after", it)) }
        before?.let { add(Chip("before", it)) }
    }
}

object SearchQueryParser {

    fun parse(raw: String): SearchFilter {
        var text: String = ""
        var from: String? = null
        var to: String? = null
        var unread = false
        var flagged = false
        var hasAttachment = false
        var after: String? = null
        var before: String? = null

        val tokens = tokenize(raw)
        for (tok in tokens) {
            val lower = tok.lowercase()
            when {
                lower.startsWith("from:") -> from = tok.substring(5).trim().trim('"').ifBlank { null } ?: from
                lower.startsWith("to:") -> to = tok.substring(3).trim().trim('"').ifBlank { null } ?: to
                lower == "is:unread" -> unread = true
                lower == "is:flagged" -> flagged = true
                lower == "has:attachment" -> hasAttachment = true
                lower.startsWith("after:") -> after = tok.substring(6).trim().trim('"').takeIf { it.matches(DATE_RE) } ?: after
                lower.startsWith("before:") -> before = tok.substring(7).trim().trim('"').takeIf { it.matches(DATE_RE) } ?: before
                lower.startsWith("-") -> { /* exclusion token: negative text handled in FTS prefix */
                    val ex = tok.substring(1)
                    if (ex.isNotBlank()) text += " -$ex"
                }
                else -> text += " $tok"
            }
        }
        return SearchFilter(
            text = text.trim().replace(Regex("\\s+"), " "),
            from = from, to = to,
            unreadOnly = unread, flaggedOnly = flagged, hasAttachment = hasAttachment,
            after = after, before = before,
        )
    }

    private val DATE_RE = Regex("""\d{4}-\d{2}-\d{2}""")

    /** Tokenizer that keeps quoted phrases together. */
    private fun tokenize(raw: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuote = false
        fun flush() {
            if (sb.isNotBlank()) out.add(sb.toString().trim())
            sb.clear()
        }
        for (c in raw) {
            when {
                c == '"' -> { inQuote = !inQuote; if (!inQuote) flush() else if (sb.isNotBlank()) sb.append(' ') }
                c.isWhitespace() && !inQuote -> flush()
                else -> sb.append(c)
            }
        }
        flush()
        return out
    }

    /** Converts free text to an FTS4 MATCH query (phrase → "a b", tokens ANDed). */
    fun toFtsQuery(filter: SearchFilter, extraTerms: List<String> = emptyList()): String? {
        val parts = mutableListOf<String>()
        filter.text.split(" ").filter { it.isNotBlank() }.forEach { t ->
            val clean = t.replace(Regex("""["*()]"""), "")
            if (clean.isNotBlank()) parts += "\"$clean\""
        }
        extraTerms.forEach { parts += "\"$it\"" }
        if (parts.isEmpty()) return null // repository handles "no text" queries itself
        return parts.joinToString(" AND ")
    }
}
