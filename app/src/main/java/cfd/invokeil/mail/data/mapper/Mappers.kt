package cfd.invokeil.mail.data.mapper

import cfd.invokeil.mail.data.local.EmailEntity
import cfd.invokeil.mail.data.local.EmailFtsEntity
import cfd.invokeil.mail.data.local.IdentityEntity
import cfd.invokeil.mail.data.local.MailboxEntity
import cfd.invokeil.mail.data.local.ftsOf
import cfd.invokeil.mail.data.local.mailboxIdsOf
import cfd.invokeil.mail.data.remote.jmap.EmailDto
import cfd.invokeil.mail.data.remote.jmap.IdentityDto
import cfd.invokeil.mail.data.remote.jmap.MailboxDto
import cfd.invokeil.mail.data.remote.jmap.parseInstantToEpochMillis
import cfd.invokeil.mail.data.remote.jmap.addressesToDisplay
import cfd.invokeil.mail.core.network.Http
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** JMAP DTO → Room entity mappers. Server keywords map to typed columns + JSON. */
object Mappers {
    private val json: Json = Http.json

    fun mailbox(dto: MailboxDto, accountId: String): MailboxEntity = MailboxEntity(
        id = dto.id,
        accountId = accountId,
        name = dto.name ?: "",
        parentId = dto.parentId,
        role = dto.role?.takeIf { it.isNotBlank() },
        sortOrder = dto.sortOrder ?: 0,
        totalEmails = dto.totalEmails ?: 0,
        unreadEmails = dto.unreadEmails ?: 0,
        isSubscribed = dto.isSubscribed ?: true,
    )

    fun email(dto: EmailDto, accountId: String): EmailEntity {
        val keywords = dto.keywords ?: emptyMap()
        val from = dto.from?.firstOrNull()
        return EmailEntity(
            id = dto.id,
            accountId = accountId,
            blobId = dto.blobId,
            threadId = dto.threadId ?: dto.id,
            subject = dto.subject ?: "",
            preview = dto.preview ?: "",
            receivedAt = parseInstantToEpochMillis(dto.receivedAt)
                ?: parseInstantToEpochMillis(dto.sentAt)
                ?: System.currentTimeMillis(),
            sentAt = parseInstantToEpochMillis(dto.sentAt),
            size = dto.size ?: 0,
            fromName = from?.name,
            fromEmail = from?.email,
            toDisplay = addressesToDisplay(dto.to),
            ccDisplay = addressesToDisplay(dto.cc),
            seen = keywords.containsKey("\$seen"),
            flagged = keywords.containsKey("\$flagged"),
            isDraft = keywords.containsKey("\$draft"),
            answered = keywords.containsKey("\$answered"),
            keywordsJson = json.encodeToString(MapSerializer(String.serializer(), Boolean.serializer()), keywords),
            mailboxIdsJson = json.encodeToString(MapSerializer(String.serializer(), Boolean.serializer()), dto.mailboxIds ?: emptyMap()),
            hasAttachment = dto.hasAttachment ?: false,
            pendingSync = 0,
            bodyFetched = false,
            unsubscribeLink = dto.listUnsubscribe?.firstOrNull()?.extractUnsubscribeUrl(),
            attachmentMetaJson = dto.attachments?.let { json.encodeToString(ListSerializer(AttachmentMeta.serializer()), it.map { a -> AttachmentMeta.from(a) }) },
        )
    }

    fun identity(dto: IdentityDto, accountId: String): IdentityEntity = IdentityEntity(
        id = dto.id,
        accountId = accountId,
        name = dto.name,
        email = dto.email ?: "",
        textSignature = dto.textSignature,
        htmlSignature = dto.htmlSignature,
        mayDelete = dto.mayDelete ?: true,
        isDefault = false,
    )

    private fun String.extractUnsubscribeUrl(): String? {
        // List-Unsubscribe: <mailto:unsub@x.com> or <https://x.com/u>
        val m = Regex("""<(https?://[^>]+|mailto:[^>]+)>""").find(this) ?: return null
        return m.groupValues[1]
    }
}

@kotlinx.serialization.Serializable
data class AttachmentMeta(
    val blobId: String? = null,
    val type: String? = null,
    val name: String? = null,
    val size: Long? = null,
    val isInline: Boolean? = null,
    val cid: String? = null,
) {
    companion object {
        fun from(a: cfd.invokeil.mail.data.remote.jmap.AttachmentDto) = AttachmentMeta(
            blobId = a.blobId, type = a.type, name = a.name, size = a.size,
            isInline = a.isInline, cid = a.cid,
        )
    }
}

typealias AttachmentMetaList = List<AttachmentMeta>

fun String.parseAttachmentMeta(): List<AttachmentMeta> = try {
    Http.json.decodeFromString(ListSerializer(AttachmentMeta.serializer()), this)
} catch (_: Exception) {
    emptyList() }
