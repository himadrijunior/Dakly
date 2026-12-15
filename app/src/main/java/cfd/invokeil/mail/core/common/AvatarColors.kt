package cfd.invokeil.mail.core.common

/**
 * Deterministic initial-avatar palette (DESIGN_SYSTEM §1.3).
 * Color is stable per sender: hash of the email address selects one of 10 colors.
 */
object AvatarColors {
    data class Swatch(val bg: Long, val label: String)

    val palette = listOf(
        Swatch(0xFFF2764A, "coral"),
        Swatch(0xFF8B93E8, "periwinkle"),
        Swatch(0xFF7C8DA6, "slate"),
        Swatch(0xFF1E8A4C, "green"),
        Swatch(0xFF0A84C6, "blue"),
        Swatch(0xFFC65D8F, "rose"),
        Swatch(0xFF8A6BC9, "violet"),
        Swatch(0xFFC98A2D, "amber"),
        Swatch(0xFF3E9B8F, "teal"),
        Swatch(0xFF5B6472, "graphite"),
    )

    fun forAddress(email: String?): Swatch {
        val key = (email ?: "?").trim().lowercase().ifBlank { "?" }
        var h = 2166136261L
        for (c in key) {
            h = (h xor c.code.toLong()) * 16777619L
            h = h and 0xFFFFFFFFL
        }
        return palette[(h % palette.size).toInt()]
    }

    /** 1 or 2 initials: first letter of first name (+ first of last name when present). */
    fun initials(name: String?, email: String?): String {
        val src = name?.trim().orEmpty().ifBlank {
            email?.substringBefore('@')?.replace("""[._\-+]""".toRegex(), " ")?.trim().orEmpty()
        }
        val parts = src.split(Regex("\\s+")).filter { it.isNotBlank() }
        return when {
            parts.size >= 2 -> (parts[0].first() + "" + parts[1].first()).uppercase()
            parts.size == 1 -> parts[0].take(1).uppercase()
            else -> "?"
        }
    }
}
