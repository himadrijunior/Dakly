package cfd.invokeil.mail.data.remote.jmap

import cfd.invokeil.mail.core.common.AppError
import cfd.invokeil.mail.core.common.HttpCodeException
import cfd.invokeil.mail.core.network.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder

/**
 * JMAP client per RFC 8620/8621 (batched method calls, back-references, blob
 * upload/download, discovery). One instance per app; per-account sessions
 * cached by the account repository.
 *
 * Golden rules encoded here:
 *  - All mail work goes through JMAP; session-only REST mail routes never called.
 *  - Authorization: Bearer <device key> (or HTTP Basic for app-passwords).
 */
class JmapClient(
    private val http: Http,
) {
    private val json: Json = Http.json

    companion object {
        const val USING = "urn:ietf:params:jmap:core"
        const val USING_MAIL = "urn:ietf:params:jmap:mail"
        const val USING_SUBMISSION = "urn:ietf:params:jmap:submission"
        val HEADERS_PROPS = listOf("header:List-Unsubscribe")

        /** Email/get properties for list sync (headers + preview, NO bodies — lazy). */
        val LIST_PROPS = listOf(
            "id", "blobId", "threadId", "mailboxIds", "keywords", "size", "receivedAt", "sentAt",
            "from", "to", "cc", "subject", "preview", "hasAttachment",
        ) + HEADERS_PROPS
    }

    // ------------------------------------------------------------------ auth

    private fun authHeader(credential: Credential): String = when (credential) {
        is Credential.Bearer -> "Bearer ${credential.token}"
        is Credential.Basic -> {
            val raw = "${credential.username}:${credential.password}"
            "Basic " + java.util.Base64.getEncoder().encodeToString(raw.toByteArray(Charsets.UTF_8))
        }
    }

    sealed class Credential {
        data class Bearer(val token: String) : Credential()
        data class Basic(val username: String, val password: String) : Credential()
    }

    // ------------------------------------------------------------- discovery

    /** GET {base}/.well-known/jmap → session (also validates this IS a Mailflare/JMAP server). */
    suspend fun discover(baseUrl: String, credential: Credential): JmapSession {
        val url = baseUrl.trimEnd('/') + "/.well-known/jmap"
        val body = http.execute(
            Request.Builder().url(url).header("Authorization", authHeader(credential)).get().build()
        )
        val obj = json.parseToJsonElement(body).jsonObject
        val session = json.decodeFromJsonElement(JmapSession.serializer(), obj)
        if (session.apiUrl.isNullOrBlank()) {
            throw AppError.UnexpectedResponse("The server responded, but it doesn't look like a Mailflare JMAP server.")
        }
        return session
    }

    /** Resolves a possibly-relative session URL against the server base. */
    fun resolveUrl(serverBaseUrl: String, url: String?): String {
        if (url.isNullOrBlank()) return ""
        return if (url.startsWith("http://") || url.startsWith("https://")) url
        else serverBaseUrl.trimEnd('/') + "/" + url.trimStart('/')
    }

    // ------------------------------------------------------------ batch calls

    data class MethodCall(val name: String, val args: JsonObject, val id: String)

    fun methodCallBuilder(): MethodCallBuilder = MethodCallBuilder()

    class MethodCallBuilder {
        val calls = mutableListOf<MethodCall>()
        private var n = 0

        fun add(name: String, args: JsonObject): Pair<String, String> {
            val id = "c${n++}"
            calls.add(MethodCall(name, args, id))
            return id to name
        }

        /** Back-reference: use a previous call's result array as this argument. */
        fun addBackRef(name: String, resultOf: String, resultName: String, path: String, extraArgs: JsonObject): Pair<String, String> {
            val id = "c${n++}"
            val args = JsonObject(extraArgs.toMutableMap().apply {
                put("#ids", buildJsonObject {
                    put("resultOf", resultOf)
                    put("name", resultName)
                    put("path", path)
                })
            })
            calls.add(MethodCall(name, args, id))
            return id to name
        }

        fun build(): JsonArray = buildJsonArray {
            calls.forEach { c ->
                add(buildJsonArray {
                    add(JsonPrimitive(c.name))
                    add(c.args)
                    add(JsonPrimitive(c.id))
                })
            }
        }
    }

    /**
     * Executes a JMAP request. Returns the raw methodResponses array.
     * A top-level "error" response (bad credentials etc.) throws Unauthorized.
     */
    suspend fun request(apiUrl: String, credential: Credential, methodCalls: JsonArray, using: List<String> = listOf(USING, USING_MAIL, USING_SUBMISSION)): JsonArray {
        val payload = buildJsonObject {
            put("using", JsonArray(using.map { JsonPrimitive(it) }))
            put("methodCalls", methodCalls)
        }
        val body = http.execute(
            Request.Builder()
                .url(apiUrl)
                .header("Authorization", authHeader(credential))
                .header("Accept", "application/json")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
        )
        if (body.isBlank()) throw AppError.UnexpectedResponse("Empty response from the JMAP endpoint.")
        val obj = json.parseToJsonElement(body).jsonObject
        // 401 at HTTP layer throws Unauthorized already; some servers return 200 + "error".
        if (obj["error"] is JsonObject || obj["error"]?.jsonPrimitive?.contentOrNull?.isNotBlank() == true) {
            val err = obj["error"]
            val desc = (err as? JsonObject)?.strAt("description")
                ?: (err as? JsonPrimitive)?.contentOrNull
                ?: "The server rejected the JMAP session."
            throw AppError.Unauthorized(desc)
        }
        return obj.arrAt("methodResponses") ?: throw AppError.UnexpectedResponse("Malformed JMAP response (no methodResponses).")
    }

    /** Extracts typed results from a methodResponses array, keyed by call id. */
    fun parseResponses(responses: JsonArray): Map<String, Pair<String, JsonObject>> {
        val out = mutableMapOf<String, Pair<String, JsonObject>>()
        for (el in responses) {
            val arr = el.jsonArray
            if (arr.size < 2) continue
            val name = arr[0].jsonPrimitive.contentOrNull ?: continue
            val result = arr[1] as? JsonObject ?: continue
            val id = if (arr.size >= 3) arr[2].jsonPrimitive.contentOrNull ?: "" else ""
            if (name == "error") {
                throw problemFrom(result)
            }
            out[id] = name to result
        }
        return out
    }

    private fun problemFrom(result: JsonObject): AppError {
        val type = result.strAt("type") ?: "unknown"
        return when (type) {
            "cannotCalculateChanges" -> AppError.CannotCalculateChanges("The sync state expired; Dakly will rebuild the window.")
            "stateExpired" -> AppError.StateExpired("The sync state expired; Dakly will rebuild the window.")
            "accountNotFound", "accountNotSupportedByMethod" -> AppError.Unauthorized("This account isn't available on the server.")
            "notFound" -> AppError.NotFound("The server no longer has this item.")
            else -> AppError.JmapProblem(type, result.strAt("detail") ?: "The server reported a problem ($type).")
        }
    }

    /** Finds the single response for a given method name; throws JmapProblem when the slot is an error. */
    fun responseFor(responses: JsonArray, callId: String): JsonObject {
        for (el in responses) {
            val arr = el.jsonArray
            val id = if (arr.size >= 3) arr[2].jsonPrimitive.contentOrNull ?: "" else ""
            if (id == callId) {
                val name = arr[0].jsonPrimitive.contentOrNull ?: ""
                if (name == "error") throw problemFrom(arr[1] as? JsonObject ?: JsonObject(emptyMap()))
                return arr[1] as? JsonObject ?: JsonObject(emptyMap())
            }
        }
        throw AppError.UnexpectedResponse("Missing JMAP response for $callId.")
    }

    // ------------------------------------------------------------------ blobs

    class UploadResult(val accountId: String?, val blobId: String, val expires: String?)

    suspend fun upload(uploadUrl: String, credential: Credential, bytes: ByteArray, contentType: String, fileName: String): UploadResult {
        val url = uploadUrl.replace("{fileName}", URLEncoder.encode(fileName, "UTF-8"))
            .replace("{blobId}", "")
            .let { if (it.contains("?")) it else "$it?name=${URLEncoder.encode(fileName, "UTF-8")}" }
        val body = http.execute(
            Request.Builder()
                .url(url)
                .header("Authorization", authHeader(credential))
                .post(bytes.toRequestBody(contentType.toMediaType()))
                .build()
        )
        val obj = json.parseToJsonElement(body).jsonObject
        val blobId = obj.strAt("blobId")
            ?: obj.strAt("id")
            ?: throw AppError.UnexpectedResponse("Blob upload returned no blobId.")
        return UploadResult(obj.strAt("accountId"), blobId, obj.strAt("expires"))
    }

    fun downloadUrlFor(downloadUrlTemplate: String, accountId: String, blobId: String, name: String, type: String): String {
        val safeName = URLEncoder.encode(name.ifBlank { "file" }, "UTF-8")
        return downloadUrlTemplate
            .replace("{accountId}", accountId)
            .replace("{blobId}", blobId)
            .replace("{name}", safeName)
            .replace("{type}", URLEncoder.encode(type.ifBlank { "application/octet-stream" }, "UTF-8"))
    }

    suspend fun download(downloadUrlTemplate: String, credential: Credential, accountId: String, blobId: String, name: String, type: String): ByteArray = withContext(Dispatchers.IO) {
        val url = downloadUrlFor(downloadUrlTemplate, accountId, blobId, name, type)
        http.ok.newCall(Request.Builder().url(url).header("Authorization", authHeader(credential)).get().build())
            .execute().use { resp ->
                if (resp.code == 401) throw HttpCodeException(401, "")
                if (!resp.isSuccessful) throw HttpCodeException(resp.code, try { resp.body?.string() ?: "" } catch (_: Exception) { "" })
                resp.body?.bytes() ?: ByteArray(0)
            }
    }

    // ------------------------------------------------------------- list parse

    fun parseEmailList(result: JsonObject): List<EmailDto> {
        val list = result.arrAt("list") ?: return emptyList()
        return list.mapNotNull { el -> parseEmail(el) }
    }

    fun parseEmail(el: JsonElement): EmailDto? {
        return try {
            val obj = el as? JsonObject ?: return null
            EmailDto(
                id = obj.strAt("id") ?: return null,
                blobId = obj.strAt("blobId"),
                threadId = obj.strAt("threadId"),
                mailboxIds = parseBoolMap(obj["mailboxIds"]),
                keywords = parseBoolMap(obj["keywords"]),
                size = obj.intAt("size"),
                receivedAt = obj.strAt("receivedAt"),
                sentAt = obj.strAt("sentAt"),
                from = parseAddresses(obj["from"]),
                to = parseAddresses(obj["to"]),
                cc = parseAddresses(obj["cc"]),
                bcc = parseAddresses(obj["bcc"]),
                subject = obj.strAt("subject"),
                preview = obj.strAt("preview"),
                hasAttachment = obj.boolAt("hasAttachment") ?: false,
                attachments = parseAttachments(obj["attachments"]),
                listUnsubscribe = parseStringList(obj["header:List-Unsubscribe"]),
            )
        } catch (_: Exception) {
            null
        }
    }

    fun parseBody(result: JsonObject, emailId: String): Pair<String?, String?>? {
        val list = result.arrAt("list") ?: return null
        for (el in list) {
            val obj = el as? JsonObject ?: continue
            if (obj.strAt("id") != emailId) continue
            val bodyValues = obj.objAt("bodyValues")
            val textBody = obj.arrAt("textBody")
            val htmlBody = obj.arrAt("htmlBody")
            var text: String? = null
            var html: String? = null
            if (textBody != null && textBody.size > 0) {
                val partId = (textBody[0] as? JsonObject)?.strAt("partId")
                if (partId != null && bodyValues != null) {
                    text = (bodyValues[partId] as? JsonObject)?.strAt("value")
                }
            }
            if (htmlBody != null && htmlBody.size > 0) {
                val partId = (htmlBody[0] as? JsonObject)?.strAt("partId")
                if (partId != null && bodyValues != null) {
                    html = (bodyValues[partId] as? JsonObject)?.strAt("value")
                }
            }
            return text to html
        }
        return null
    }

    private fun parseBoolMap(el: JsonElement?): Map<String, Boolean>? {
        val obj = el as? JsonObject ?: return null
        val out = mutableMapOf<String, Boolean>()
        obj.forEach { (k, v) ->
            out[k] = try { v.jsonPrimitive.booleanOrNull ?: (v.jsonPrimitive.contentOrNull == "true") } catch (_: Exception) { false }
        }
        return out
    }

    private fun parseAddresses(el: JsonElement?): List<EmailAddress>? {
        val arr = el as? JsonArray ?: return null
        val out = arr.mapNotNull { it.toEmailAddress() }
        return out.ifEmpty { null }
    }

    private fun parseAttachments(el: JsonElement?): List<AttachmentDto>? {
        val arr = el as? JsonArray ?: return null
        val out = arr.mapNotNull { a ->
            val obj = a as? JsonObject ?: return@mapNotNull null
            AttachmentDto(
                blobId = obj.strAt("blobId"),
                type = obj.strAt("type"),
                name = obj.strAt("name"),
                size = obj.intAt("size"),
                isInline = obj.boolAt("isInline"),
                cid = obj.strAt("cid"),
                disposition = obj.strAt("disposition"),
            )
        }
        return out.ifEmpty { null }
    }

    private fun parseStringList(el: JsonElement?): List<String>? {
        val arr = el as? JsonArray ?: return null
        return arr.mapNotNull { runCatching { it.jsonPrimitive.contentOrNull }.getOrNull() }
    }
}
