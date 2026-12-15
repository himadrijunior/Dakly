package cfd.invokeil.mail.data.remote.rest

import cfd.invokeil.mail.core.common.AppError
import cfd.invokeil.mail.core.common.HttpCodeException
import cfd.invokeil.mail.core.common.mapHttpCode
import cfd.invokeil.mail.core.network.Http
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.contentOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Non-JMAP REST surface of Mailflare, strictly limited to what an app
 * credential can use (plan §3/§15):
 *   - POST /api/auth/device (sign-in, password or MFA challenge — union schema)
 *   - DELETE /api/auth/device (self sign-out)
 *   - GET /api/devices, DELETE /api/devices/{id}  (feature-detected; may be session-only)
 *   - Calendar REST (calendar:read/write scoped key — feature-detected)
 *   - Admin v1 (admin-scoped key — feature-detected)
 *   - PUT /api/mobile/push — STUB for phase 2 only, never called in v1
 * Session-only routes (/api/messages*, /api/drafts*, /api/send, threads, bulk)
 * are NEVER called from this app (golden rule #2).
 */
@Singleton
class MailflareRest @Inject constructor(
    private val http: Http,
) {
    private val json = Http.json

    // ------------------------------------------------------------- device auth

    sealed class DeviceAuthResult {
        data class Success(
            /** VERIFY(M0): tolerant parse of the device-key field name. */
            val deviceKey: String,
            val accountId: String?,
            val raw: JsonObject,
        ) : DeviceAuthResult()

        data class MfaRequired(
            /** VERIFY(M0): tolerant parse of the MFA challenge token field name. */
            val challengeToken: String,
            val raw: JsonObject,
        ) : DeviceAuthResult()
    }

    suspend fun signInWithPassword(baseUrl: String, email: String, password: String, deviceName: String): DeviceAuthResult =
        postDeviceAuth(baseUrl, buildJsonObjectFor(email = email, password = password, deviceName = deviceName))

    suspend fun signInWithChallenge(baseUrl: String, challengeToken: String, code: String, deviceName: String): DeviceAuthResult =
        postDeviceAuth(baseUrl, buildJsonObjectFor(challengeToken = challengeToken, code = code, deviceName = deviceName))

    private fun buildJsonObjectFor(
        email: String? = null,
        password: String? = null,
        challengeToken: String? = null,
        code: String? = null,
        deviceName: String,
    ): JsonObject = kotlinx.serialization.json.buildJsonObject {
        put("deviceName", deviceName)
        if (email != null) put("email", email)
        if (password != null) put("password", password)
        if (challengeToken != null) put("challengeToken", challengeToken)
        if (code != null) put("code", code)
    }

    /**
     * POST /api/auth/device with the union schema {email,password,deviceName} or
     * {challengeToken,code,deviceName}. Response field names are one of the two
     * VERIFY items: parsed tolerantly across known candidates; unrecognized
     * shapes raise UnexpectedResponse with the (secret-free) key list so the
     * M0 smoke run can confirm and we tighten the contract.
     */
    private suspend fun postDeviceAuth(baseUrl: String, body: JsonObject): DeviceAuthResult {
        val respBody = http.execute(
            Request.Builder()
                .url(baseUrl.trimEnd('/') + "/api/auth/device")
                .header("Accept", "application/json")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
        )
        if (respBody.isBlank()) throw AppError.UnexpectedResponse("The server returned an empty sign-in response.")
        val obj = try {
            json.parseToJsonElement(respBody).jsonObject
        } catch (_: Exception) {
            throw AppError.UnexpectedResponse("The server returned a non-JSON sign-in response (check the server version).")
        }

        // MFA challenge?
        val challenge = firstString(
            obj,
            "challengeToken", "challenge_token",
            nested = listOf("challenge" to "token", "mfa" to "token", "data" to "challengeToken"),
        )
        val mfaRequired = obj["mfaRequired"]?.toString()?.contains("true", ignoreCase = true) == true ||
            obj["requiresMfa"]?.toString()?.contains("true", ignoreCase = true) == true ||
            obj["twoFactorRequired"]?.toString()?.contains("true", ignoreCase = true) == true
        if (challenge != null && (mfaRequired || challenge.isNotBlank())) {
            return DeviceAuthResult.MfaRequired(challenge, obj)
        }
        if (mfaRequired) {
            // Server says MFA but no challenge token found → honest failure.
            throw AppError.UnexpectedResponse("The server asked for two-factor verification but the response shape was not understood.")
        }

        // Success: find the device key.
        val key = firstString(
            obj,
            "key", "deviceKey", "apiKey", "token", "accessToken", "jmapKey",
            nested = listOf("device" to "key", "data" to "key", "data" to "apiKey"),
        ) ?: throw AppError.UnexpectedResponse(
            "Sign-in succeeded but the key field was missing (got fields: ${obj.keys.joinToString(", ").take(120)})."
        )
        val accountId = firstString(obj, "accountId", "account_id", nested = listOf("data" to "accountId"))
        return DeviceAuthResult.Success(key, accountId, obj)
    }

    /** DELETE /api/auth/device — self-revoke on sign-out (best effort). */
    suspend fun signOutDevice(baseUrl: String, bearer: String): Boolean = try {
        http.execute(
            Request.Builder().url(baseUrl.trimEnd('/') + "/api/auth/device")
                .header("Authorization", "Bearer $bearer")
                .delete()
                .build()
        )
        true
    } catch (e: Exception) {
        false
    }

    // --------------------------------------------------- signed-in devices list

    @Serializable
    data class DeviceEntry(
        val id: String,
        val name: String?,
        val lastActiveAt: Long?,
        val platform: String?,
        val current: Boolean? = null,
    )

    /**
     * GET /api/devices with the device key. This endpoint is documented as
     * web-session auth upstream (VERIFY item 3): 401/403 → null → the devices
     * screen shows the honest "manage on your server" state.
     */
    suspend fun listDevices(baseUrl: String, bearer: String): List<DeviceEntry>? {
        val body = try {
            http.execute(
                Request.Builder().url(baseUrl.trimEnd('/') + "/api/devices")
                    .header("Authorization", "Bearer $bearer")
                    .get().build()
            )
        } catch (e: HttpCodeException) {
            if (e.code == 401 || e.code == 403) return null
            throw e
        }
        val obj = try {
            json.parseToJsonElement(body).jsonObject
        } catch (_: Exception) {
            throw AppError.UnexpectedResponse("The devices list was not valid JSON.")
        }
        val arr = (obj["devices"] as? JsonArray)
            ?: (obj["data"] as? JsonArray)
            ?: (obj.arr())
        return arr?.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o.strAt("id") ?: o.strAt("deviceId") ?: return@mapNotNull null
            DeviceEntry(
                id = id,
                name = o.strAt("name") ?: o.strAt("deviceName"),
                lastActiveAt = o.strAt("lastActiveAt")?.let { iso ->
                    try { java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli() } catch (_: Exception) { null }
                },
                platform = o.strAt("platform") ?: o.strAt("deviceType") ?: o.strAt("type"),
                current = o["current"]?.toString()?.contains("true", ignoreCase = true)
                    ?: o["isCurrent"]?.toString()?.contains("true", ignoreCase = true),
            )
        } ?: throw AppError.UnexpectedResponse("The devices list shape was not understood.")
    }

    suspend fun revokeDevice(baseUrl: String, bearer: String, deviceId: String) {
        http.execute(
            Request.Builder().url(baseUrl.trimEnd('/') + "/api/devices/$deviceId")
                .header("Authorization", "Bearer $bearer")
                .delete()
                .build()
        )
    }

    // ---------------------------------------------------------------- calendar

    @Serializable
    data class CalendarEvent(
        val id: String,
        val title: String? = null,
        val description: String? = null,
        val location: String? = null,
        val startIso: String? = null,
        val endIso: String? = null,
        val calendarId: String? = null,
        val allDay: Boolean? = null,
    )

    /**
     * Calendar REST with a calendar-scoped key (feature-detected; endpoint
     * shape VERIFY at M9 against a live server — tolerant parsing, honest
     * errors, never fake data).
     */
    suspend fun listEvents(baseUrl: String, calendarKey: String, fromIso: String, toIso: String): List<CalendarEvent> {
        val url = baseUrl.trimEnd('/') + "/api/calendar/events?from=" +
            kotlinx.serialization.json.JsonPrimitive(fromIso).toString().trim('"') +
            "&to=" + kotlinx.serialization.json.JsonPrimitive(toIso).toString().trim('"')
        val body = try {
            http.execute(
                Request.Builder().url(url).header("Authorization", "Bearer $calendarKey").get().build()
            )
        } catch (e: HttpCodeException) {
            if (e.code == 401 || e.code == 403) throw AppError.Unauthorized("This key can't read the calendar (needs calendar:read scope).")
            if (e.code == 404) throw AppError.NotFound("Calendar isn't enabled on this server.")
            throw e
        }
        val obj = try { json.parseToJsonElement(body).jsonObject } catch (_: Exception) {
            throw AppError.UnexpectedResponse("Calendar response was not JSON.")
        }
        val arr = (obj["events"] as? JsonArray) ?: (obj["data"] as? JsonArray)
            ?: ((obj["events"] as? JsonArray) ?: obj.arr())
        return arr?.mapNotNull { el -> parseEvent(el as? JsonObject) } ?: emptyList()
    }

    suspend fun createOrUpdateEvent(baseUrl: String, calendarKey: String, eventId: String?, payload: JsonObject): CalendarEvent {
        val url = if (eventId == null) baseUrl.trimEnd('/') + "/api/calendar/events"
        else baseUrl.trimEnd('/') + "/api/calendar/events/" + eventId
        val body = http.execute(
            Request.Builder().url(url)
                .header("Authorization", "Bearer $calendarKey")
                .header("Accept", "application/json")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
        )
        val obj = try { json.parseToJsonElement(body).jsonObject } catch (_: Exception) {
            throw AppError.UnexpectedResponse("Calendar save response was not JSON.")
        }
        val ev = obj.objAt("event") ?: obj.objAt("data") ?: obj
        return parseEvent(ev) ?: throw AppError.UnexpectedResponse("Calendar save response shape was not understood.")
    }

    private fun parseEvent(o: JsonObject?): CalendarEvent? {
        o ?: return null
        val id = o.strAt("id") ?: o.strAt("eventId") ?: return null
        return CalendarEvent(
            id = id,
            title = o.strAt("title") ?: o.strAt("summary") ?: o.strAt("name"),
            description = o.strAt("description"),
            location = o.strAt("location"),
            startIso = o.strAt("start") ?: o.strAt("startDate") ?: o.strAt("startIso"),
            endIso = o.strAt("end") ?: o.strAt("endDate") ?: o.strAt("endIso"),
            calendarId = o.strAt("calendarId"),
            allDay = o["allDay"]?.toString()?.contains("true", ignoreCase = true),
        )
    }

    // ------------------------------------------------------------------- admin

    @Serializable
    data class AdminSnapshot(
        val domains: Int?,
        val accounts: Int?,
        val mailboxes: Int?,
        val storageUsedBytes: Long?,
        val raw: Map<String, String>,
    )

    /** Admin v1 endpoints (read-only; admin key never grants mail access). */
    suspend fun adminStats(baseUrl: String, adminKey: String): AdminSnapshot {
        suspend fun get(path: String): JsonObject? = try {
            val b = http.execute(
                Request.Builder().url(baseUrl.trimEnd('/') + path)
                    .header("Authorization", "Bearer $adminKey").get().build()
            )
            json.parseToJsonElement(b).jsonObject
        } catch (e: HttpCodeException) {
            null
        }
        val domains = get("/api/v1/domains")
        val accounts = get("/api/v1/accounts")
        val mailboxes = get("/api/v1/mailboxes")
        val storage = get("/api/v1/storage")
        val raw = mutableMapOf<String, String>()
        return AdminSnapshot(
            domains = countOf(domains),
            accounts = countOf(accounts),
            mailboxes = countOf(mailboxes),
            storageUsedBytes = (storage?.objAt("usage") ?: storage)?.intAt("used")
                ?: storage?.intAt("usedBytes")
                ?: storage?.intAt("totalUsed"),
            raw = raw,
        )
    }

    suspend fun adminList(baseUrl: String, adminKey: String, path: String): JsonArray? = try {
        val b = http.execute(
            Request.Builder().url(baseUrl.trimEnd('/') + path)
                .header("Authorization", "Bearer $adminKey").get().build()
        )
        val obj = json.parseToJsonElement(b).jsonObject
        (obj.arr()) ?: (obj["data"] as? JsonArray)
    } catch (e: HttpCodeException) {
        null
    } catch (_: Exception) {
        null
    }

    private fun countOf(obj: JsonObject?): Int? {
        obj ?: return null
        obj.intAt("total")?.let { return it.toInt() }
        obj.intAt("count")?.let { return it.toInt() }
        (obj["items"] as? JsonArray)?.let { return it.size }
        (obj["data"] as? JsonArray)?.let { return it.size }
        (obj["domains"] as? JsonArray)?.let { return it.size }
        (obj["accounts"] as? JsonArray)?.let { return it.size }
        return null
    }

    // -------------------------------------------------- push registration (v2 stub)

    /**
     * PUT /api/mobile/push — intentionally NOT called in v1 (server support is
     * APNs-only today; no FCM upstream). Kept as a typed stub so phase 2 lands
     * without touching call sites. VERIFY(M0): exact request shape.
     */
    suspend fun registerPushToken(baseUrl: String, bearer: String, payload: JsonObject): Boolean = try {
        http.execute(
            Request.Builder().url(baseUrl.trimEnd('/') + "/api/mobile/push")
                .header("Authorization", "Bearer $bearer")
                .put(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
        )
        true
    } catch (_: Exception) {
        false
    }

    // --------------------------------------------------------------- helpers

    private fun JsonObject?.strAt(key: String): String? {
        this ?: return null
        return this[key]?.jsonPrimitive?.contentOrNull
    }

    private fun JsonObject?.intAt(key: String): Long? {
        this ?: return null
        return this[key]?.jsonPrimitive?.longOrNullSafe()
    }

    private fun JsonObject?.objAt(key: String): JsonObject? {
        this ?: return null
        return this[key] as? JsonObject
    }

    private fun JsonObject.arr(): JsonArray? {
        for ((_, v) in this) {
            (v as? JsonArray)?.let { return it }
        }
        return null
    }

    private fun kotlinx.serialization.json.JsonElement.longOrNullSafe(): Long? = try {
        jsonPrimitive.longOrNull ?: jsonPrimitive.contentOrNull?.toLongOrNull()
    } catch (_: Exception) {
        null
    }

    private fun firstString(obj: JsonObject, vararg keys: String, nested: List<Pair<String, String>> = emptyList()): String? {
        for (k in keys) {
            val v = obj[k] ?: continue
            val s = try { v.jsonPrimitive.contentOrNull } catch (_: Exception) { null }
            if (!s.isNullOrBlank()) return s
        }
        for ((parent, child) in nested) {
            val p = obj[parent] as? JsonObject ?: continue
            val s = try { p[child]?.jsonPrimitive?.contentOrNull } catch (_: Exception) { null }
            if (!s.isNullOrBlank()) return s
        }
        return null
    }
}
