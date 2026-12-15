package cfd.invokeil.mail.data.remote.jmap

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull

/**
 * JMAP types, shaped for RFC 8620/8621 as served by Mailflare. Tolerant parsing:
 * unknown keys ignored, nullable everything the server may omit. All field
 * names verified against the Mailflare server contract (see ARCHITECTURE_PLAN
 * §3–§6 and the M0 smoke script for the two VERIFY items).
 */

@Serializable
data class JmapSession(
    val username: String? = null,
    val apiUrl: String? = null,
    val downloadUrl: String? = null,
    val uploadUrl: String? = null,
    val eventSourceUrl: String? = null,
    val accounts: Map<String, JmapAccount> = emptyMap(),
    val primaryAccounts: Map<String, String> = emptyMap(),
)

@Serializable
data class JmapAccount(
    val name: String? = null,
    val isPersonal: Boolean? = null,
    /** Zero-access (E2E) accounts report true → honest read-only state (screen 23). */
    val isReadOnly: Boolean? = null,
)

@Serializable
data class EmailAddress(
    val name: String? = null,
    val email: String? = null,
)

@Serializable
data class AttachmentDto(
    val blobId: String? = null,
    val type: String? = null,
    val name: String? = null,
    val size: Long? = null,
    val isInline: Boolean? = null,
    val cid: String? = null,
    val disposition: String? = null,
)

@Serializable
data class EmailDto(
    val id: String,
    val blobId: String? = null,
    val threadId: String? = null,
    val mailboxIds: Map<String, Boolean>? = null,
    val keywords: Map<String, Boolean>? = null,
    val size: Long? = null,
    val receivedAt: String? = null, // ISO 8601 date-time (as "receivedAt" OffsetDateTime)
    val sentAt: String? = null,
    val from: List<EmailAddress>? = null,
    val to: List<EmailAddress>? = null,
    val cc: List<EmailAddress>? = null,
    val bcc: List<EmailAddress>? = null,
    val subject: String? = null,
    val preview: String? = null,
    val hasAttachment: Boolean? = null,
    val attachments: List<AttachmentDto>? = null,
    val bodyValues: Map<String, BodyValue>? = null,
    val textBody: List<EmailBodyPart>? = null,
    val htmlBody: List<EmailBodyPart>? = null,
    /** Pseudo-property when "header:List-Unsubscribe" is requested. */
    val listUnsubscribe: List<String>? = null,
)

@Serializable
data class BodyValue(
    val value: String = "",
    val isEncodingProblem: Boolean? = null,
    val isTruncated: Boolean? = null,
)

@Serializable
data class EmailBodyPart(
    val partId: String? = null,
    val type: String? = null,
)

@Serializable
data class MailboxDto(
    val id: String,
    val name: String? = null,
    val parentId: String? = null,
    val role: String? = null,
    val sortOrder: Long? = null,
    val totalEmails: Long? = null,
    val unreadEmails: Long? = null,
    val isSubscribed: Boolean? = null,
)

@Serializable
data class ThreadDto(
    val id: String,
    val emails: List<String>? = null,
    val snippet: String? = null,
)

@Serializable
data class IdentityDto(
    val id: String,
    val name: String? = null,
    val email: String? = null,
    val mayDelete: Boolean? = null,
    val textSignature: String? = null,
    val htmlSignature: String? = null,
    val replyTo: List<EmailAddress>? = null,
)

@Serializable
data class EmailSubmissionDto(
    val id: String? = null,
    val emailId: String? = null,
    val identityId: String? = null,
    val envelope: EnvelopeDto? = null,
)

@Serializable
data class EnvelopeDto(
    val mailFrom: Address? = null,
    val mailTo: List<Address>? = null,
) {
    @Serializable
    data class Address(val email: String? = null)
}

/** Generic changes response (Email/changes, Mailbox/changes, Thread/changes…). */
@Serializable
data class ChangesDto(
    val accountId: String? = null,
    val oldState: String? = null,
    val newState: String? = null,
    val hasMoreChanges: Boolean? = null,
    val created: List<String> = emptyList(),
    val updated: List<String> = emptyList(),
    val destroyed: List<String> = emptyList(),
)

@Serializable
data class EmailSetResult(
    val accountId: String? = null,
    val oldState: String? = null,
    val newState: String? = null,
    val created: Map<String, EmailCreated>? = null,
    val updated: Map<String, JsonElement>? = null,
    val destroyed: List<String> = emptyList(),
    val notCreated: Map<String, ProblemDetails>? = null,
    val notUpdated: Map<String, ProblemDetails>? = null,
    val notDestroyed: Map<String, ProblemDetails>? = null,
)

@Serializable
data class EmailCreated(
    val id: String? = null,
    val blobId: String? = null,
)

@Serializable
data class ProblemDetails(
    val type: String? = null,
    val title: String? = null,
    val status: Long? = null,
    val detail: String? = null,
)

// ---------------------------------------------------------------------------
// JSON navigation helpers (robust against shape drift; VERIFY items resolved
// by tolerant field-name candidates rather than guesswork — M0 script confirms).
// ---------------------------------------------------------------------------

fun JsonObject.strAt(key: String): String? =
    this[key]?.jsonPrimitive?.contentOrNull

fun JsonObject.objAt(key: String): JsonObject? =
    this[key] as? JsonObject

fun JsonObject.arrAt(key: String): JsonArray? =
    this[key] as? JsonArray

fun JsonObject.intAt(key: String): Long? = try {
    this[key]?.jsonPrimitive?.longOrNull
} catch (_: Exception) {
    null
}

fun JsonObject.boolAt(key: String): Boolean? = try {
    this[key]?.jsonPrimitive?.booleanOrNull
} catch (_: Exception) {
    null
}

/** Parses an RFC 8621 EmailAddress which may be {"name","email"} or a bare string. */
fun JsonElement.toEmailAddress(): EmailAddress? {
    return when (this) {
        is JsonObject -> EmailAddress(
            name = this.strAt("name"),
            email = this.strAt("email") ?: this.strAt("address"),
        )
        else -> try {
            EmailAddress(email = this.jsonPrimitive.contentOrNull)
        } catch (_: Exception) {
            null
        }
    }
}

fun parseInstantToEpochMillis(iso: String?): Long? {
    if (iso.isNullOrBlank()) return null
    return try {
        java.time.OffsetDateTime.parse(iso).toInstant().toEpochMilli()
    } catch (_: Exception) {
        try {
            java.time.Instant.parse(iso).toEpochMilli()
        } catch (_: Exception) {
            null
        }
    }
}

fun addressesToDisplay(list: List<EmailAddress>?): String? {
    if (list.isNullOrEmpty()) return null
    return list.mapNotNull { it.name ?: it.email }.joinToString(", ").ifBlank { null }
}
