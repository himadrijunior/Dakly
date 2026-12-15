package cfd.invokeil.mail.feature.message

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import cfd.invokeil.mail.core.common.AppError
import cfd.invokeil.mail.core.common.normalize
import cfd.invokeil.mail.data.mapper.parseAttachmentMeta
import cfd.invokeil.mail.data.repository.AccountRepository
import cfd.invokeil.mail.data.repository.AttachmentRepository
import cfd.invokeil.mail.data.repository.IdentityRepository
import cfd.invokeil.mail.data.repository.OutboxRepository
import cfd.invokeil.mail.data.repository.SyncRepository
import cfd.invokeil.mail.ui.components.ErrorCard
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Screen 16 state: safe download/open of a single attachment. */
@HiltViewModel
class AttachmentViewerViewModel @Inject constructor(
    private val syncRepository: SyncRepository,
    private val attachmentRepository: AttachmentRepository,
    private val accountRepository: AccountRepository,
) : ViewModel() {

    data class State(
        val emailId: String? = null,
        val name: String = "",
        val downloading: Boolean = false,
        val downloadedPath: String? = null,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun download(emailId: String, name: String) {
        _state.value = _state.value.copy(downloading = true, error = null, name = name)
        viewModelScope.launch {
            try {
                val account = accountRepository.accounts().firstOrNull()
                    ?: throw AppError.NotFound("Account removed.")
                val session = accountRepository.cachedSession(account.accountId)
                    ?: accountRepository.fetchSession(account)
                // Read attachment meta + blob id from the email row
                syncRepository.fetchBody(account.accountId, emailId).onFailure { throw it }
                val email = syncRepository.emailById(emailId)
                    ?: throw AppError.NotFound("Message not cached.")
                val meta = (email.attachmentMetaJson ?: "[]").parseAttachmentMeta()
                    .firstOrNull { it.name == name }
                    ?: throw AppError.NotFound("Attachment \"$name\" wasn't found on this message.")
                val blobId = meta.blobId ?: throw AppError.NotFound("This attachment has no downloadable blob.")
                val bytes = syncRepository.downloadBlob(account.accountId, blobId, name, meta.type ?: "application/octet-stream")
                    ?: throw AppError.Server("The server didn't return the file.")
                val file = attachmentRepository.download(bytes, name)
                _state.value = _state.value.copy(downloading = false, downloadedPath = file.absolutePath)
            } catch (t: Throwable) {
                _state.value = _state.value.copy(downloading = false, error = normalize(t).detail)
            }
        }
    }
}

/** Screen 16 — Attachment viewer: preview meta, download with progress, open/share. */
@Composable
fun AttachmentViewerScreen(nav: NavController, emailId: String, attachmentName: String) {
    val vm: AttachmentViewerViewModel = hiltViewModel()
    val state by vm.state.collectAsState()
    val x = LocalDaklyExtraColors.current
    val context = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(emailId, attachmentName) { vm.download(emailId, attachmentName) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                "Attachment",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            androidx.compose.material3.Icon(
                IconsDakly.close, contentDescription = "Back",
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable { nav.popBackStack() }
                    .padding(6.dp),
            )
        }
        Spacer(Modifier.height(28.dp))
        androidx.compose.material3.Icon(
            IconsDakly.description, contentDescription = null,
            tint = x.accentSolid, modifier = Modifier.size(72.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(attachmentName, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(20.dp))

        when {
            state.downloading -> {
                androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                Spacer(Modifier.height(8.dp))
                Text("Downloading…", style = MaterialTheme.typography.labelMedium, color = x.textSecondary)
            }
            state.error != null -> {
                ErrorCard(state.error ?: "Download failed.") { vm.download(emailId, attachmentName) }
            }
            state.downloadedPath != null -> {
                Text("Saved on this device", style = MaterialTheme.typography.bodyMedium, color = x.success)
                Spacer(Modifier.height(10.dp))
                cfd.invokeil.mail.ui.components.TextButtonDakly("Open with…") {
                    val file = java.io.File(state.downloadedPath!!)
                    // Authority must match the manifest (".files"); getUriForFile is
                    // guarded — a bad path throws IllegalArgumentException otherwise.
                    runCatching {
                        val uri = androidx.core.content.FileProvider.getUriForFile(
                            context, context.packageName + ".files", file)
                        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "*/*")
                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(android.content.Intent.createChooser(intent, "Open with"))
                    }
                }
                Spacer(Modifier.height(6.dp))
                cfd.invokeil.mail.ui.components.TextButtonDakly("Share") {
                    val file = java.io.File(state.downloadedPath!!)
                    runCatching {
                        val uri = androidx.core.content.FileProvider.getUriForFile(
                            context, context.packageName + ".files", file)
                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "*/*"
                            putExtra(android.content.Intent.EXTRA_STREAM, uri)
                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(android.content.Intent.createChooser(intent, "Share"))
                    }
                }
            }
        }
    }
}


