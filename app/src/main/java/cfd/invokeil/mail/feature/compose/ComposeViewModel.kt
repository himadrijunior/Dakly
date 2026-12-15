package cfd.invokeil.mail.feature.compose

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cfd.invokeil.mail.MainActivity
import cfd.invokeil.mail.core.datastore.AppearanceRepository
import cfd.invokeil.mail.data.local.EmailEntity
import cfd.invokeil.mail.data.local.IdentityEntity
import cfd.invokeil.mail.data.repository.AccountRepository
import cfd.invokeil.mail.data.repository.AttachmentRepository
import cfd.invokeil.mail.data.repository.EmailRepository
import cfd.invokeil.mail.data.repository.IdentityRepository
import cfd.invokeil.mail.data.repository.OutboxRepository
import cfd.invokeil.mail.work.SyncScheduler
import cfd.invokeil.mail.ui.components.IconsDakly
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import javax.inject.Inject

/**
 * Compose state (screen 10): autosave (local + debounced), identity selector,
 * reply/forward prefill, attachments staged immediately, send → outbox
 * pipeline with the undo window. No fake schedule-send (unverified server
 * feature — hidden per golden rule 9).
 */
@HiltViewModel
class ComposeViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val emailRepository: EmailRepository,
    private val identityRepository: IdentityRepository,
    private val outboxRepository: OutboxRepository,
    private val attachmentRepository: AttachmentRepository,
    private val appearanceRepository: AppearanceRepository,
    private val syncScheduler: SyncScheduler,
) : ViewModel() {

    data class UiAttachment(val name: String, val size: Long, val type: String, val pending: OutboxRepository.PendingAttachment)

    data class State(
        val accountId: String? = null,
        val fromEmail: String = "",
        val fromName: String? = null,
        val identityId: String? = null,
        val identities: List<IdentityEntity> = emptyList(),
        val to: String = "",
        val cc: String = "",
        val bcc: String = "",
        val subject: String = "",
        val body: String = "",
        val showCc: Boolean = false,
        val attachments: List<UiAttachment> = emptyList(),
        val savedAt: String? = null,
        val sending: Boolean = false,
        val error: String? = null,
        val inReplyTo: String? = null,
        val references: List<String> = emptyList(),
        val replyToEmail: EmailEntity? = null,
        val draftRow: Long? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var lastAutosave = 0L

    fun init(replyToEmailId: String?, mode: String) {
        if (_state.value.accountId != null) return
        viewModelScope.launch {
            val account = accountRepository.accounts().firstOrNull { !it.needsReauth } ?: return@launch
            identityRepository.refresh(account.accountId)
            val list = identityRepository.observeForAccount(account.accountId)
            var identity: IdentityEntity? = null
            list.collect { ids ->
                if (ids.isNotEmpty() && identity == null) {
                    identity = ids.firstOrNull { it.isDefault } ?: ids.first()
                    _state.value = _state.value.copy(
                        accountId = account.accountId,
                        identities = ids,
                        identityId = identity?.id,
                        fromEmail = identity?.email ?: account.email,
                        fromName = identity?.name ?: account.displayName,
                    )
                    prefillReply(replyToEmailId, mode)
                } else if (ids.isNotEmpty()) {
                    _state.value = _state.value.copy(identities = ids)
                }
            }
        }
        // mailto: deep link prefill
        cfd.invokeil.mail.MailtoBus.pending?.let { uri ->
            handleMailto(uri)
            cfd.invokeil.mail.MailtoBus.pending = null
        }
    }

    private fun handleMailto(uri: Uri) {
        // Uri.getQueryParameter throws UnsupportedOperationException on OPAQUE
        // URIs — and every mailto: URI is opaque → crashed on every mailto: link.
        // Parse the scheme-specific part manually instead.
        val ssp = uri.schemeSpecificPart ?: ""
        val address = ssp.substringBefore('?').trim()
        val params = ssp.substringAfter('?', "")
            .split('&')
            .mapNotNull { pair ->
                val k = pair.substringBefore('=')
                val v = pair.substringAfter('=', "")
                if (k.isBlank()) null else k to runCatching { java.net.URLDecoder.decode(v, "UTF-8") }.getOrDefault(v)
            }
            .toMap()
        _state.value = _state.value.copy(
            to = address,
            subject = params["subject"] ?: "",
            body = params["body"] ?: "",
        )
    }

    private fun prefillReply(emailId: String?, mode: String) {
        if (emailId == null) return
        viewModelScope.launch {
            val email = emailRepository.email(emailId) ?: return@launch
            when (mode) {
                "reply", "replyAll" -> {
                    val ccList = if (mode == "replyAll") email.ccDisplay.orEmpty() else ""
                    _state.value = _state.value.copy(
                        replyToEmail = email,
                        to = email.fromEmail ?: "",
                        cc = ccList,
                        subject = if (email.subject.startsWith("Re:")) email.subject else "Re: ${email.subject}",
                        body = quoted(email),
                        inReplyTo = email.id,
                        references = listOf(email.id),
                        showCc = ccList.isNotBlank(),
                    )
                }
                "forward" -> {
                    _state.value = _state.value.copy(
                        replyToEmail = email,
                        to = "",
                        subject = if (email.subject.startsWith("Fwd:")) email.subject else "Fwd: ${email.subject}",
                        body = quoted(email),
                    )
                }
            }
        }
    }

    private fun quoted(email: EmailEntity): String = buildString {
        append("\n\n---------- Forwarded message ----------\n")
        append("From: ${email.fromName ?: ""} <${email.fromEmail}>\n")
        append("Date: ${cfd.invokeil.mail.core.common.TimeFormat.fullDate(email.receivedAt)}\n")
        append("Subject: ${email.subject}\n\n")
        append(email.bodyText ?: email.preview)
    }

    fun update(transform: (State) -> State) {
        _state.value = transform(_state.value)
        scheduleAutosave()
    }

    private fun scheduleAutosave() {
        val acc = _state.value.accountId ?: return
        val now = System.currentTimeMillis()
        if (now - lastAutosave < 4000) return
        lastAutosave = now
        viewModelScope.launch {
            delay(2500) // debounce
            val s = _state.value
            if (s.to.isBlank() && s.subject.isBlank() && s.body.isBlank()) return@launch
            val rowId = outboxRepository.saveLocalDraft(
                outboxRepository.get(s.draftRow ?: 0),
                OutboxRepository.DraftData(
                    accountId = acc,
                    identityId = s.identityId,
                    fromEmail = s.fromEmail,
                    fromName = s.fromName,
                    to = s.to.split(",", ";").map { it.trim() }.filter { it.isNotBlank() },
                    cc = s.cc.split(",", ";").map { it.trim() }.filter { it.isNotBlank() },
                    bcc = s.bcc.split(",", ";").map { it.trim() }.filter { it.isNotBlank() },
                    subject = s.subject,
                    bodyText = s.body,
                    inReplyTo = s.inReplyTo,
                    references = s.references,
                    attachments = s.attachments.map { it.pending },
                ),
            )
            _state.value = _state.value.copy(
                draftRow = rowId,
                savedAt = DateTimeFormatter.ofPattern("h:mm a").format(OffsetDateTime.now()),
            )
        }
    }

    fun cycleIdentity() {
        val s = _state.value
        if (s.identities.isEmpty()) return
        val idx = s.identities.indexOfFirst { it.id == s.identityId }
        val next = s.identities.getOrNull((idx + 1).mod(s.identities.size)) ?: return
        viewModelScope.launch {
            identityRepository.setDefault(s.accountId ?: return@launch, next.id)
        }
        _state.value = s.copy(identityId = next.id, fromEmail = next.email, fromName = next.name)
    }

    fun attach(uri: Uri, displayName: String) {
        val acc = _state.value.accountId ?: return
        viewModelScope.launch {
            try {
                val pending = attachmentRepository.stagePicked(uri, displayName)
                _state.value = _state.value.copy(
                    attachments = _state.value.attachments +
                        UiAttachment(pending.name, pending.size, pending.type, pending),
                )
            } catch (t: Throwable) {
                _state.value = _state.value.copy(error = t.message ?: "Couldn't attach the file.")
            }
        }
    }

    fun removeAttachment(a: UiAttachment) {
        _state.value = _state.value.copy(attachments = _state.value.attachments.filter { it != a })
    }

    fun send() {
        val s = _state.value
        val acc = s.accountId ?: return
        val recipients = s.to.split(",", ";").map { it.trim() }.filter { it.isNotBlank() }
        if (recipients.isEmpty()) {
            _state.value = s.copy(error = "Add at least one recipient.")
            return
        }
        _state.value = s.copy(sending = true)
        viewModelScope.launch {
            val rowId = outboxRepository.enqueueSend(
                OutboxRepository.DraftData(
                    accountId = acc,
                    identityId = s.identityId,
                    fromEmail = s.fromEmail,
                    fromName = s.fromName,
                    to = recipients,
                    cc = s.cc.split(",", ";").map { it.trim() }.filter { it.isNotBlank() },
                    bcc = s.bcc.split(",", ";").map { it.trim() }.filter { it.isNotBlank() },
                    subject = s.subject,
                    bodyText = s.body,
                    inReplyTo = s.inReplyTo,
                    references = s.references,
                    attachments = s.attachments.map { it.pending },
                ),
            )
            // remove the local draft shadow (it's now a send pipeline entry)
            s.draftRow?.let { if (it != rowId) outboxRepository.discard(it) }
            syncScheduler.kickOutbox(acc)
        }
    }

    fun discardOrKeep() {
        // drafts are kept by design (Leaving compose keeps the draft — flow 4.2)
    }
}
