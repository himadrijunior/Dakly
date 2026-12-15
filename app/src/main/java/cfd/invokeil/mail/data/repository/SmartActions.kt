package cfd.invokeil.mail.data.repository

import cfd.invokeil.mail.data.local.EmailEntity

/**
 * On-device smart-action detection (UX_FLOWS §6). Local-only: nothing ever
 * leaves the device; codes are never logged or shown in notifications.
 * Max ONE pill per row, chosen by priority:
 *   Copy code > Track package > Add to calendar > View attachment > Unsubscribe
 */
object SmartActions {

    enum class PillType(val priority: Int) {
        COPY_CODE(0),
        TRACK_PACKAGE(1),
        ADD_TO_CALENDAR(2),
        VIEW_ATTACHMENT(3),
        UNSUBSCRIBE(4),
    }

    sealed class Pill {
        abstract val type: PillType
        abstract val label: String

        data class CopyCode(val code: String, override val label: String = "Copy code: $code") : Pill() {
            override val type get() = PillType.COPY_CODE
        }

        data class TrackPackage(val carrier: String, val trackingId: String) : Pill() {
            override val type get() = PillType.TRACK_PACKAGE
            override val label: String = "Track package"
        }

        data class AddToCalendar(val whenHint: String) : Pill() {
            override val type get() = PillType.ADD_TO_CALENDAR
            override val label: String = "Add to calendar"
        }

        data class ViewAttachment(val fileName: String?) : Pill() {
            override val type get() = PillType.VIEW_ATTACHMENT
            override val label: String = fileName?.takeIf { it.isNotBlank() }?.let { "View attachment · $it" } ?: "View attachment"
        }

        data class Unsubscribe(val url: String) : Pill() {
            override val type get() = PillType.UNSUBSCRIBE
            override val label: String = "Unsubscribe"
        }
    }

    private val OTP_KEYWORDS = listOf(
        "code", "otp", "pin", "password", "verification", "verify", "passcode",
        "one-time", "one time", "2fa", "two-factor", "security code", "confirm",
        "confirmation", "authentication",
    )

    private val CODE_RE = Regex("""(?<![\w.\-])(?!(19|20)\d{2}(?![\d]))(\d{4,8})(?![\w.\-])""")
    private val ALPHA_CODE_RE = Regex("""(?<![\w])([A-Z0-9]{6,8})(?![\w])""")
    private val DATE_NOISE_RE = Regex("""\b\d{1,2}[/-]\d{1,2}([/-]\d{2,4})?\b""")
    private val PHONE_NOISE_RE = Regex("""\b\+?\d[\d\-\s]{8,}\b""")

    private val TRACKERS = listOf(
        Regex("""\b(1Z[0-9A-Z]{16})\b""") to "UPS",
        Regex("""\b([A-Z]{2}\d{9}[A-Z]{2})\b""") to "DHL",
        Regex("""\b(\d{12})\b""") to "FedEx",
        Regex("""\b(9400[12]\d{8,12})\b""") to "USPS",
    )
    private val TRACK_WORDS = listOf("track", "shipment", "package", "order", "delivery", "dhl", "fedex", "ups", "usps")

    private val CALENDAR_WORDS = listOf("invite", "invitation", "appointment", "meeting", "schedule", "reservation", "event", "calendar")
    private val DATE_HINT_RE = Regex("""\b(?:Mon|Tue|Wed|Thu|Fri|Sat|Sun)[a-z]*,?\s+\w+ \d{1,2}\b|\b(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)[a-z]* \d{1,2}\b|\b\d{1,2}:\d{2}\s*(?:AM|PM)?\b""")

    /** Picks the single highest-priority pill for an email (row, detail, search). */
    fun detect(email: EmailEntity, bodyText: String? = null): Pill? {
        val haystack = listOfNotNull(email.subject, email.preview, bodyText?.take(2048)).joinToString("\n").lowercase()

        detectOtp(email, bodyText)?.let { return it }
        detectTracking(haystack)?.let { return it }
        detectCalendar(haystack)?.let { return it }
        detectUnsubscribe(email)?.let { return it }
        detectAttachment(email)?.let { return it }
        return null
    }

    /**
     * OTP: keyword near a 4–8 digit (or A-Z0-9) candidate. False pills are
     * worse than none: require keyword presence and filter date/phone noise;
     * bail on ambiguity or low confidence.
     */
    fun detectOtp(email: EmailEntity, bodyText: String? = null): Pill.CopyCode? {
        val subject = email.subject ?: ""
        val preview = email.preview ?: ""
        val body = bodyText?.take(2048) ?: ""
        val subjectHasKeyword = subject.lowercase().containsAny(OTP_KEYWORDS)
        val bodyHasKeyword = (subject + "\n" + preview + "\n" + body).lowercase().containsAny(OTP_KEYWORDS)
        if (!bodyHasKeyword) return null

        val searchSpace = listOfNotNull(subject, preview, body).joinToString("\n")
        val scrubbed = searchSpace
            .replace(DATE_NOISE_RE, " ")
            .replace(PHONE_NOISE_RE, " ")

        val candidates = CODE_RE.findAll(scrubbed).map { it.groupValues[2] }.toList()
        val finalCandidates = if (candidates.size >= 2) {
            // Dedupe identical codes (repeated in template) keeps them valid.
            val distinct = candidates.distinct()
            if (distinct.size > 2) return null else distinct
        } else candidates

        val chosen = finalCandidates.firstOrNull { it.length in 4..8 && it.first() != '0' } ?: return null

        // Confidence: keyword in subject OR keyword within 40 chars of the code.
        val near = subjectHasKeyword || run {
            val idx = scrubbed.indexOf(chosen)
            idx >= 0 && scrubbed.substring(maxOf(0, idx - 40), minOf(scrubbed.length, idx + chosen.length + 40))
                .lowercase().containsAny(OTP_KEYWORDS)
        }
        if (!near) return null

        // Reject obvious years / prices.
        if (chosen.length == 4 && chosen.toIntOrNull() in 1900..2100) {
            val yearContext = scrubbed.indexOf(chosen).let { i ->
                i >= 0 && scrubbed.substring(maxOf(0, i - 12), i).contains(Regex("""\b(19|20)\d\d\b"""))
            }
            if (yearContext) return null
        }
        return Pill.CopyCode(chosen)
    }

    fun detectTracking(haystack: String): Pill.TrackPackage? {
        if (!haystack.containsAny(TRACK_WORDS)) return null
        for ((re, carrier) in TRACKERS) {
            re.find(haystack)?.let { return Pill.TrackPackage(carrier, it.groupValues[1]) }
        }
        return null
    }

    fun detectCalendar(haystack: String): Pill.AddToCalendar? {
        if (!haystack.containsAny(CALENDAR_WORDS)) return null
        val m = DATE_HINT_RE.find(haystack) ?: return null
        return Pill.AddToCalendar(m.value)
    }

    fun detectUnsubscribe(email: EmailEntity): Pill.Unsubscribe? {
        val link = email.unsubscribeLink ?: return null
        if (!link.startsWith("http") && !link.startsWith("mailto:")) return null
        return Pill.Unsubscribe(link)
    }

    fun detectAttachment(email: EmailEntity): Pill.ViewAttachment? {
        if (!email.hasAttachment) return null
        return Pill.ViewAttachment(null)
    }

    private fun String.containsAny(words: List<String>): Boolean {
        val l = this.lowercase()
        return words.any { l.contains(it) }
    }
}
