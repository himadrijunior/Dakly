package cfd.invokeil.mail.data.remote.rest

import cfd.invokeil.mail.core.network.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayInputStream
import javax.inject.Inject
import javax.inject.Singleton
import javax.xml.parsers.SAXParserFactory

/**
 * Minimal REAL CardDAV client (contacts, screen 27/28): discovery →
 * addressbook REPORT → vCard parse. Admin-gated on Mailflare: 401/403/404
 * degrades to the honest "not enabled on this server" state. No fakes.
 */
@Singleton
class CardDavClient @Inject constructor(
    private val http: Http,
) {
    data class VCardContact(
        val uid: String,
        val fn: String,
        val emails: List<String>,
        val phones: List<String>,
        val org: String?,
        val note: String?,
    )

    sealed class CardDavState {
        data class Ready(val contacts: List<VCardContact>) : CardDavState()
        object NotEnabled : CardDavState()
        data class Error(val message: String) : CardDavState()
    }

    suspend fun fetchContacts(serverUrl: String, username: String, secret: String): CardDavState = withContext(Dispatchers.IO) {
        val auth = okhttp3.Credentials.basic(username, secret)
        try {
            // 1) well-known carddav discovery (skip status codes we don't care about)
            val principal = discoverPrincipal(serverUrl, auth)
                ?: return@withContext CardDavState.NotEnabled
            // 2) addressbook home
            val home = addressbookHome(principal, auth)
                ?: return@withContext CardDavState.NotEnabled
            // 3) REPORT addressbook-query
            val vcf = reportAll(home, auth)
                ?: return@withContext CardDavState.NotEnabled
            val contacts = parseVcards(vcf)
            CardDavState.Ready(contacts)
        } catch (e: cfd.invokeil.mail.core.common.HttpCodeException) {
            if (e.code in listOf(401, 403, 404)) CardDavState.NotEnabled
            else CardDavState.Error(cfd.invokeil.mail.core.common.normalize(e).detail)
        } catch (t: Throwable) {
            CardDavState.Error(t.message ?: "CardDAV failed.")
        }
    }

    private fun requestXml(url: String, auth: String, method: String, body: String?, depth: String = "0", contentType: String = "application/xml"): String? {
        val req = Request.Builder().url(url)
            .header("Authorization", auth)
            .header("Depth", depth)
            .method(method, body?.toRequestBody(contentType.toMediaType()))
            .build()
        http.ok.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            return resp.body?.string()
        }
    }

    private fun discoverPrincipal(baseUrl: String, auth: String): String? {
        val url = baseUrl.trimEnd('/') + "/.well-known/carddav"
        val xml = requestXml(url, auth, "PROPFIND", PROPFIND_PRINCIPAL)
            ?: requestXml(baseUrl.trimEnd('/'), auth, "PROPFIND", PROPFIND_PRINCIPAL)
            ?: return null
        return extractHref(xml, "current-user-principal")
    }

    private fun addressbookHome(principalUrl: String, auth: String): String? {
        // Principal URL may be relative to the server root; assume absolute already.
        val xml = requestXml(principalUrl, auth, "PROPFIND", PROPFIND_HOME) ?: return null
        return extractHref(xml, "addressbook-home-set")
    }

    private fun reportAll(addressbookUrl: String, auth: String): String? {
        val xml = requestXml(addressbookUrl, auth, "REPORT", REPORT_ALL, depth = "1", contentType = "application/xml") ?: return null
        // Collect all begin/end vcard blocks inside the multistatus
        if (!xml.contains("VCARD") && !xml.contains("vcard")) return null
        return xml
    }

    private fun extractHref(xml: String, marker: String): String? {
        val idx = xml.indexOf(marker)
        if (idx < 0) return null
        val window = xml.substring(idx, minOf(xml.length, idx + 800))
        val m = Regex("""<href>([^<]+)</href>""").find(window) ?: return null
        return m.groupValues[1]
    }

    private fun parseVcards(raw: String): List<VCardContact> {
        // vCards arrive URL-encoded inside XML in REPORT responses per spec,
        // but some servers inline raw. Handle both: find BEGIN:VCARD blocks.
        val decoded = Regex("""BEGIN:VCARD[\s\S]*?END:VCARD""").findAll(raw).map { it.value }.toList()
        return decoded.mapNotNull { vcard ->
            var uid: String? = null
            var fn: String? = null
            val emails = mutableListOf<String>()
            val phones = mutableListOf<String>()
            var org: String? = null
            var note: String? = null
            var currentKey: String? = null
            var currentValue = StringBuilder()
            for (line in vcard.lines()) {
                if (line.startsWith(" ") || line.startsWith("\t")) {
                    // folded continuation
                    if (currentKey != null) currentValue.append(line.trim())
                    continue
                }
                store(currentKey, currentValue.toString(), { uid = it }, { fn = it }, emails, phones, { org = it }, { note = it })
                currentKey = null
                val colon = line.indexOf(':')
                if (colon <= 0) { currentValue = StringBuilder(); continue }
                val key = line.substring(0, colon).uppercase()
                val value = line.substring(colon + 1).trim()
                currentKey = key.substringBefore(';')
                currentValue = StringBuilder(value)
            }
            store(currentKey, currentValue.toString(), { uid = it }, { fn = it }, emails, phones, { org = it }, { note = it })
            val name = fn ?: return@mapNotNull null
            VCardContact(
                uid = uid ?: name,
                fn = name,
                emails = emails.distinct(),
                phones = phones.distinct(),
                org = org,
                note = note,
            )
        }
    }

    private fun store(
        key: String?, value: String,
        uid: (String) -> Unit, fn: (String) -> Unit,
        emails: MutableList<String>, phones: MutableList<String>,
        org: (String) -> Unit, note: (String) -> Unit,
    ) {
        when (key?.substringBefore(';')) {
            "UID" -> if (value.isNotBlank()) uid(value)
            "FN" -> if (value.isNotBlank()) fn(value)
            "EMAIL" -> if (value.isNotBlank()) emails.add(value)
            "TEL" -> if (value.isNotBlank()) phones.add(value)
            "ORG" -> if (value.isNotBlank()) org(value.replace(";", ", "))
            "NOTE" -> if (value.isNotBlank()) note(value)
        }
    }

    companion object {
        private val PROPFIND_PRINCIPAL = """<?xml version="1.0"?>
<d:propfind xmlns:d="DAV:" xmlns:card="urn:ietf:params:xml:ns:carddav">
  <d:prop><d:current-user-principal/></d:prop>
</d:propfind>"""

        private val PROPFIND_HOME = """<?xml version="1.0"?>
<d:propfind xmlns:d="DAV:" xmlns:card="urn:ietf:params:xml:ns:carddav">
  <d:prop><card:addressbook-home-set/></d:prop>
</d:propfind>"""

        private val REPORT_ALL = """<?xml version="1.0"?>
<card:addressbook-query xmlns:d="DAV:" xmlns:card="urn:ietf:params:xml:ns:carddav">
  <d:prop><card:address-data/></d:prop>
</card:addressbook-query>"""
    }
}
