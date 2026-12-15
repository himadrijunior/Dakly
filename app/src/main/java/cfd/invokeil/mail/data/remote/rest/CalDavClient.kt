package cfd.invokeil.mail.data.remote.rest

import cfd.invokeil.mail.core.network.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Minimal REAL CalDAV client (screens 25/26): well-known discovery →
 * calendar-home REPORT (RFC 4791 calendar-query, time-range) → VEVENT parse.
 * Mailflare may gate DAV behind an admin switch; 401/403/404 degrade to the
 * honest "Not enabled on this server" state. No invented endpoints.
 */
@Singleton
class CalDavClient @Inject constructor(
    private val http: Http,
) {
    data class VEvent(
        val uid: String,
        val summary: String,
        val start: Long,
        val end: Long,
        val location: String?,
        val description: String?,
        val attendees: List<String>,
    )

    sealed class CalDavState {
        data class Ready(val events: List<VEvent>) : CalDavState()
        object NotEnabled : CalDavState()
        data class Error(val message: String) : CalDavState()
    }

    suspend fun fetchEvents(serverUrl: String, username: String, secret: String, from: Instant, to: Instant): CalDavState = withContext(Dispatchers.IO) {
        val auth = okhttp3.Credentials.basic(username, secret)
        try {
            val principal = discoverPrincipal(serverUrl, auth) ?: return@withContext CalDavState.NotEnabled
            val home = calendarHome(principal, auth) ?: return@withContext CalDavState.NotEnabled
            val raw = reportRange(home, auth, from, to) ?: return@withContext CalDavState.NotEnabled
            val events = parseVevents(raw)
            CalDavState.Ready(events)
        } catch (e: cfd.invokeil.mail.core.common.HttpCodeException) {
            if (e.code in listOf(401, 403, 404)) CalDavState.NotEnabled
            else CalDavState.Error(cfd.invokeil.mail.core.common.normalize(e).detail)
        } catch (t: Throwable) {
            CalDavState.Error(t.message ?: "CalDAV failed.")
        }
    }

    private fun requestXml(url: String, auth: String, method: String, body: String?, depth: String = "0"): String? {
        val req = Request.Builder().url(url)
            .header("Authorization", auth)
            .header("Depth", depth)
            .method(method, body?.toRequestBody("application/xml".toMediaType()))
            .build()
        http.ok.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            return resp.body?.string()
        }
    }

    private fun discoverPrincipal(baseUrl: String, auth: String): String? {
        val xml = requestXml(baseUrl.trimEnd('/') + "/.well-known/caldav", auth, "PROPFIND", PROPFIND_PRINCIPAL)
            ?: requestXml(baseUrl.trimEnd('/'), auth, "PROPFIND", PROPFIND_PRINCIPAL)
            ?: return null
        return extractHref(xml, "current-user-principal")
    }

    private fun calendarHome(principalUrl: String, auth: String): String? {
        val xml = requestXml(principalUrl, auth, "PROPFIND", PROPFIND_HOME) ?: return null
        return extractHref(xml, "calendar-home-set")
    }

    private fun reportRange(homeUrl: String, auth: String, from: Instant, to: Instant): String? {
        val fmt = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
        val body = REPORT_RANGE
            .replace("@FROM", fmt.format(from))
            .replace("@TO", fmt.format(to))
        val xml = requestXml(homeUrl, auth, "REPORT", body, depth = "1")
        if (xml == null || !xml.contains("VEVENT")) return null
        return xml
    }

    private fun extractHref(xml: String, marker: String): String? {
        val idx = xml.indexOf(marker)
        if (idx < 0) return null
        val window = xml.substring(idx, minOf(xml.length, idx + 800))
        val m = Regex("""<href>([^<]+)</href>""").find(window) ?: return null
        return m.groupValues[1]
    }

    /** Extracts BEGIN:VEVENT blocks (raw or XML-escaped) and parses core fields. */
    private fun parseVevents(raw: String): List<VEvent> {
        val text = raw
            .replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replace("&quot;", "\"")
        val blocks = Regex("""BEGIN:VEVENT[\s\S]*?END:VEVENT""").findAll(text).map { it.value }.toList()
        return blocks.mapNotNull { parseVevent(it) }
    }

    private fun parseVevent(block: String): VEvent? {
        var uid: String? = null
        var summary: String? = null
        var dtstart: Long? = null
        var dtend: Long? = null
        var location: String? = null
        var description: String? = null
        val attendees = mutableListOf<String>()

        var currentKey: String? = null
        val currentValue = StringBuilder()
        fun store() {
            val key = currentKey?.uppercase()?.substringBefore(';') ?: return
            val value = unescape(currentValue.toString().trim())
            when (key) {
                "UID" -> if (value.isNotBlank()) uid = value
                "SUMMARY" -> if (value.isNotBlank()) summary = value
                "DTSTART" -> dtstart = parseIcalDate(value) ?: dtstart
                "DTEND" -> dtend = parseIcalDate(value) ?: dtend
                "LOCATION" -> if (value.isNotBlank()) location = value
                "DESCRIPTION" -> if (value.isNotBlank()) description = value
                "ATTENDEE" -> EMAIL_RE.find(value)?.let { attendees.add(it.value.trim('"')) }
            }
        }
        for (line in block.lines()) {
            if (line.startsWith(" ") || line.startsWith("\t")) {
                if (currentKey != null) currentValue.append(line.trim())
                continue
            }
            store()
            currentKey = null
            val colon = line.indexOf(':')
            if (colon <= 0) { currentValue.clear(); continue }
            currentKey = line.substring(0, colon).substringBefore(';')
            currentValue.clear()
            currentValue.append(line.substring(colon + 1))
        }
        store()

        val start = dtstart ?: return null
        return VEvent(
            uid = uid ?: "evt-$start-${summary.hashCode()}",
            summary = summary ?: "(no title)",
            start = start,
            end = dtend ?: (start + 3_600_000L),
            location = location,
            description = description,
            attendees = attendees.distinct(),
        )
    }

    /**
     * iCal date forms: yyyyMMddTHHmmssZ (UTC), naive local (treated as UTC in
     * v1 — TZID params are not mapped yet), or all-day yyyyMMdd.
     */
    private fun parseIcalDate(raw: String): Long? {
        val v = raw.trim()
        return try {
            when {
                v.endsWith("Z") -> ICAL_UTC.parse(v, Instant::from).toEpochMilli()
                v.contains("T") -> ICAL_UTC.parse("${v}Z", Instant::from).toEpochMilli()
                Regex("""^\d{8}$""").matches(v) ->
                    java.time.LocalDate.parse(v, ICAL_DATE).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun unescape(v: String): String = v
        .replace("\\n", "\n")
        .replace("\\,", ",")
        .replace("\\;", ";")
        .replace("\\\\", "\\")

    companion object {
        private val EMAIL_RE = Regex("""mailto:([^\s"]+)""")

        private val ICAL_UTC = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
        private val ICAL_DATE = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd")

        private val PROPFIND_PRINCIPAL = """<?xml version="1.0"?>
<d:propfind xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
  <d:prop><d:current-user-principal/></d:prop>
</d:propfind>"""

        private val PROPFIND_HOME = """<?xml version="1.0"?>
<d:propfind xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
  <d:prop><c:calendar-home-set/></d:prop>
</d:propfind>"""

        private val REPORT_RANGE = """<?xml version="1.0"?>
<c:calendar-query xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
  <d:prop><d:getetag/></d:prop>
  <c:filter>
    <c:time-range start="@FROM" end="@TO"/>
  </c:filter>
</c:calendar-query>"""
    }
}
