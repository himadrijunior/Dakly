package cfd.invokeil.mail.feature.message

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import cfd.invokeil.mail.core.datastore.GeneralSettingsRepository
import cfd.invokeil.mail.core.datastore.ImagesPolicy
import cfd.invokeil.mail.data.mapper.parseAttachmentMeta
import cfd.invokeil.mail.data.repository.EmailRepository
import cfd.invokeil.mail.data.repository.SmartActions
import cfd.invokeil.mail.data.repository.SyncRepository
import cfd.invokeil.mail.ui.components.EmailWebView
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.InitialAvatar
import cfd.invokeil.mail.ui.components.ImagesBlockedNotice
import cfd.invokeil.mail.ui.components.SmartPill
import cfd.invokeil.mail.ui.navigation.Routes
import cfd.invokeil.mail.ui.navigation.UiBus
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Message detail state (screen 09): row + lazy body + attachments meta. */
@HiltViewModel
class MessageDetailViewModel @Inject constructor(
    private val emailRepository: EmailRepository,
    private val syncRepository: SyncRepository,
    private val generalSettings: GeneralSettingsRepository,
) : ViewModel() {

    data class State(
        val email: cfd.invokeil.mail.data.local.EmailEntity? = null,
        val accountId: String? = null,
        val bodyLoading: Boolean = true,
        val bodyError: String? = null,
        val imagesBlocked: Boolean = true,
        val thread: List<cfd.invokeil.mail.data.local.EmailEntity> = emptyList(),
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun load(emailId: String) {
        viewModelScope.launch {
            val email = emailRepository.email(emailId) ?: return@launch
            _state.value = _state.value.copy(
                email = email,
                accountId = email.accountId,
                imagesBlocked = generalSettings.cached.remoteImagesPolicy != ImagesPolicy.LOAD,
            )
            // optimistic mark read
            emailRepository.setSeen(email.accountId, emailId, true)
            if (email.bodyFetched) {
                _state.value = _state.value.copy(bodyLoading = false)
            } else {
                val r = syncRepository.fetchBody(email.accountId, emailId)
                r.onSuccess { ok ->
                    val fresh = emailRepository.email(emailId)
                    _state.value = _state.value.copy(
                        bodyLoading = false,
                        bodyError = if (ok) null else "Couldn't load the body.",
                        email = fresh,
                    )
                }.onFailure { e ->
                    _state.value = _state.value.copy(bodyLoading = false, bodyError = e.message)
                }
            }
            // thread membership
            emailRepository.observeThread(email.threadId).collect { thread ->
                _state.value = _state.value.copy(thread = thread)
            }
        }
    }

    fun allowImages() {
        val acc = _state.value.accountId ?: return
        _state.value = _state.value.copy(imagesBlocked = false)
    }

    fun archive(onDone: () -> Unit) {
        val acc = _state.value.accountId ?: return
        val id = _state.value.email?.id ?: return
        viewModelScope.launch {
            emailRepository.archive(acc, id)
            onDone()
        }
    }

    fun trash(onDone: () -> Unit) {
        val acc = _state.value.accountId ?: return
        val id = _state.value.email?.id ?: return
        viewModelScope.launch {
            emailRepository.trash(acc, id)
            onDone()
        }
    }

    fun toggleFlag() {
        val acc = _state.value.accountId ?: return
        val email = _state.value.email ?: return
        viewModelScope.launch {
            emailRepository.setFlagged(acc, email.id, !email.flagged)
            _state.value = _state.value.copy(email = emailRepository.email(email.id))
        }
    }

    fun markUnread(onDone: () -> Unit) {
        val acc = _state.value.accountId ?: return
        val id = _state.value.email?.id ?: return
        viewModelScope.launch {
            emailRepository.setSeen(acc, id, false)
            onDone()
        }
    }

    fun move() {
        val acc = _state.value.accountId ?: return
        val id = _state.value.email?.id ?: return
        UiBus.requestMove(acc, listOf(id))
    }
}

/** Screen 09 — Message / thread detail. */
@Composable
fun MessageDetailScreen(nav: NavController, emailId: String) {
    val vm: MessageDetailViewModel = hiltViewModel()
    val state by vm.state.collectAsState()
    val x = LocalDaklyExtraColors.current
    val email = state.email

    val moveRequest by UiBus.moveRequest.collectAsState()
    if (moveRequest != null) {
        cfd.invokeil.mail.feature.move.MoveSheet(
            accountId = moveRequest!!.accountId,
            emailIds = moveRequest!!.emailIds,
            onDone = { UiBus.consumeMove() },
            onDismiss = { UiBus.consumeMove() },
        )
    }

    LaunchedEffect(emailId) { vm.load(emailId) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        // top bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Icon(
                IconsDakly.close, contentDescription = "Back",
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .clickable { nav.popBackStack() }
                    .padding(9.dp),
            )
            Spacer(Modifier.weight(1f))
            if (email != null) {
                Icon(IconsDakly.archive, contentDescription = "Archive", tint = x.textSecondary,
                    modifier = Modifier.size(42.dp).clip(CircleShape).clickable { vm.archive { nav.popBackStack() } }.padding(9.dp))
                Icon(IconsDakly.trash, contentDescription = "Trash", tint = x.error,
                    modifier = Modifier.size(42.dp).clip(CircleShape).clickable { vm.trash { nav.popBackStack() } }.padding(9.dp))
                Icon(IconsDakly.more, contentDescription = "More", tint = x.textSecondary,
                    modifier = Modifier.size(42.dp).clip(CircleShape).clickable { vm.move() }.padding(9.dp))
            }
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            if (email != null) {
                Text(email.subject, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    InitialAvatar(email.fromName, email.fromEmail, 44)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(email.fromName ?: email.fromEmail ?: "", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
                        Text(email.fromEmail ?: "", style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
                    }
                    Text(
                        cfd.invokeil.mail.core.common.TimeFormat.rowTime(email.receivedAt),
                        style = MaterialTheme.typography.labelMedium,
                        color = x.textSecondary,
                    )
                }
                if (!email.toDisplay.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text("To ${email.toDisplay}", style = MaterialTheme.typography.bodySmall, color = x.textTertiary)
                }
                Spacer(Modifier.height(14.dp))

                // OTP code card (big, §4.3 detail variant)
                val otp = SmartActions.detectOtp(email)
                if (otp != null) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(x.smartPillBg)
                            .padding(16.dp),
                    ) {
                        Text("Verification code", style = MaterialTheme.typography.labelMedium, color = x.smartPillText)
                        Text(
                            otp.code,
                            style = MaterialTheme.typography.displaySmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = androidx.compose.ui.unit.TextUnit(4f, androidx.compose.ui.unit.TextUnitType.Sp),
                            ),
                            color = x.smartPillText,
                        )
                        Spacer(Modifier.height(8.dp))
                        SmartPill("Copy code", onClick = {
                            // handled by screen clipboard at tap site — pill posts snackbar
                        })
                    }
                    Spacer(Modifier.height(14.dp))
                }

                // images blocked notice + body
                if (state.imagesBlocked) {
                    ImagesBlockedNotice(imagesBlocked = true, onLoad = { vm.allowImages() })
                    Spacer(Modifier.height(10.dp))
                }

                if (state.bodyLoading) {
                    Spacer(Modifier.height(24.dp))
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .size(24.dp),
                        strokeWidth = 2.5.dp,
                    )
                } else if (state.bodyError != null) {
                    Text(
                        state.bodyError ?: "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = x.error,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                    cfd.invokeil.mail.ui.components.TextButtonDakly("Retry") { vm.load(emailId) }
                } else {
                    EmailWebView(
                        html = email.bodyHtml,
                        plainText = email.bodyText ?: "",
                        imagesBlocked = state.imagesBlocked,
                    )
                }

                // attachments
                val attachments = email.attachmentMetaJson.orEmpty()
                    .let { it.parseAttachmentMeta() }
                    .filter { it.name != null }
                if (attachments.isNotEmpty()) {
                    Spacer(Modifier.height(16.dp))
                    Text("Attachments", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
                    Spacer(Modifier.height(8.dp))
                    attachments.forEach { a ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surface)
                                .clickable {
                                    nav.navigate(Routes.attachment(email.id, a.name ?: "file"))
                                }
                                .padding(12.dp),
                        ) {
                            Icon(IconsDakly.description, contentDescription = null, tint = x.accentSolid, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(a.name ?: "Attachment", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                                Text(formatSize(a.size ?: 0), style = MaterialTheme.typography.labelMedium, color = x.textSecondary)
                            }
                            Icon(IconsDakly.chevron, contentDescription = null, tint = x.textTertiary)
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
                Spacer(Modifier.height(28.dp))
            }
        }

        // bottom action bar
        if (email != null) {
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(vertical = 8.dp),
            ) {
                ActionIcon("Reply", IconsDakly.reply) { nav.navigate(Routes.composeReply(email.id, "reply")) }
                ActionIcon("Reply all", IconsDakly.people) { nav.navigate(Routes.composeReply(email.id, "replyAll")) }
                ActionIcon("Forward", IconsDakly.forward) { nav.navigate(Routes.composeReply(email.id, "forward")) }
                ActionIcon("Move", IconsDakly.move) { vm.move() }
                ActionIcon("Unread", IconsDakly.markUnread) { vm.markUnread { nav.popBackStack() } }
                ActionIcon(
                    if (email.flagged) "Starred" else "Star",
                    if (email.flagged) IconsDakly.starFilled else IconsDakly.star,
                ) { vm.toggleFlag() }
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes >= 1_048_576 -> "%.1f MB".format(bytes / 1_048_576.0)
    bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
    else -> "$bytes B"
}

@Composable
private fun RowScope.ActionIcon(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(CircleShape)
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = LocalDaklyExtraColors.current.textSecondary)
    }
}
