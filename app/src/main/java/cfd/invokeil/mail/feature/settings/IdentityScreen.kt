package cfd.invokeil.mail.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import cfd.invokeil.mail.data.local.IdentityEntity
import cfd.invokeil.mail.data.repository.AccountRepository
import cfd.invokeil.mail.data.repository.IdentityRepository
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.DaklySegmented
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.SectionLabel
import cfd.invokeil.mail.ui.components.SettingsHeader
import cfd.invokeil.mail.ui.components.TextButtonDakly
import cfd.invokeil.mail.ui.components.UpcomingState
import cfd.invokeil.mail.ui.navigation.Routes
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Screen 18 — Account & identities. Real JMAP Identity/get data; edit via
 * Identity/set. Signature is plain text per identity. Offline = read-only
 * notice (identity changes need the server).
 */
@HiltViewModel
class IdentityViewModel @Inject constructor(
    private val identityRepository: IdentityRepository,
    val accountRepository: AccountRepository,
) : ViewModel() {

    data class Ui(
        val identities: List<IdentityEntity> = emptyList(),
        val offline: Boolean = false,
        val saving: Boolean = false,
        val saveError: String? = null,
    )

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    private var accountId: String = ""

    init {
        viewModelScope.launch {
            val acc = accountRepository.accounts().firstOrNull { !it.needsReauth }
            acc?.let {
                accountId = it.accountId
                identityRepository.refresh(it.accountId)
                identityRepository.observeForAccount(it.accountId).collect { list ->
                    _ui.value = _ui.value.copy(identities = list, offline = it.needsReauth)
                }
            }
        }
    }

    fun setDefault(identityId: String) {
        if (accountId.isBlank()) return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(saving = true, saveError = null)
            identityRepository.setDefault(accountId, identityId)
            _ui.value = _ui.value.copy(saving = false)
        }
    }

    fun saveEdits(identityId: String, name: String, signature: String) {
        if (accountId.isBlank()) return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(saving = true, saveError = null)
            val result = identityRepository.updateIdentity(accountId, identityId, name, signature)
            _ui.value = _ui.value.copy(
                saving = false,
                saveError = result.exceptionOrNull()?.let { (it as? cfd.invokeil.mail.core.common.AppError)?.detail ?: it.message },
            )
        }
    }
}

@Composable
fun IdentityScreen(nav: NavController) {
    val vm: IdentityViewModel = hiltViewModel()
    val ui by vm.ui.collectAsState()
    val x = LocalDaklyExtraColors.current
    var editing by remember { mutableStateOf<IdentityEntity?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        SettingsHeader("Account & identities", onBack = { nav.popBackStack() })

        ui.identities.firstOrNull()?.let { current ->
            Text(
                "Sending as ${current.name ?: current.email}",
                style = MaterialTheme.typography.bodyMedium,
                color = x.textSecondary,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
        }

        SectionLabel("Sender identities")
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (ui.identities.isEmpty() && !ui.offline) {
                DaklyCard {
                    Text(
                        "Fetching identities from your server…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = x.textSecondary,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            ui.identities.forEach { identity ->
                DaklyCard {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                identity.name ?: identity.email,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            if (identity.isDefault) {
                                DefaultBadge()
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(identity.email, style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
                        if (!identity.textSignature.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Signature: ${identity.textSignature!!.lineSequence().firstOrNull() ?: ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = x.textTertiary,
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            if (!identity.isDefault) {
                                TextButtonDakly("Set default") { vm.setDefault(identity.id) }
                            }
                            TextButtonDakly("Edit") { editing = identity }
                        }
                    }
                }
            }
            ui.saveError?.let {
                DaklyCard {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = x.error, modifier = Modifier.padding(16.dp))
                }
            }
            if (ui.offline) {
                DaklyCard {
                    Text(
                        "Offline — identities are read-only until you're connected.",
                        style = MaterialTheme.typography.bodySmall,
                        color = x.textSecondary,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        SectionLabel("Signature")
        Column(Modifier.padding(horizontal = 20.dp)) {
            DaklyCard {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        ui.identities.firstOrNull { it.isDefault }?.textSignature?.ifBlank { null }
                            ?: "--\nSent from Dakly",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Plain text only in v1. Appended to replies & forwards.",
                        style = MaterialTheme.typography.bodySmall,
                        color = x.textTertiary,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        UpcomingState("In-app identity creation", "Dakly can use the identities your server already exposes. Creating new aliases from the app is coming later.")
        Spacer(Modifier.height(32.dp))
    }

    editing?.let { identity ->
        var name by remember(identity.id) { mutableStateOf(identity.name ?: "") }
        var signature by remember(identity.id) { mutableStateOf(identity.textSignature ?: "") }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Edit identity") },
            text = {
                Column {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Display name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = signature,
                        onValueChange = { signature = it },
                        label = { Text("Signature (plain text)") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.saveEdits(identity.id, name, signature)
                    editing = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun DefaultBadge() {
    val x = LocalDaklyExtraColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(x.accentContainerTint)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    ) {
        Text(
            "Default",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = x.accentSolid,
        )
    }
}
