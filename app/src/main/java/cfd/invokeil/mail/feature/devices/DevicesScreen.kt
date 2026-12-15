package cfd.invokeil.mail.feature.devices

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import cfd.invokeil.mail.data.repository.AccountRepository
import cfd.invokeil.mail.data.repository.DevicesRepository
import cfd.invokeil.mail.ui.components.EmptyState
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Screen 21 — Signed-in devices; honest degrade when the endpoint is session-only. */
@HiltViewModel
class DevicesViewModel @Inject constructor(
    private val devicesRepository: DevicesRepository,
    private val accountRepository: AccountRepository,
) : ViewModel() {

    val state = MutableStateFlow<DevicesRepository.DevicesState?>(null)

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val acc = accountRepository.accounts().firstOrNull { !it.needsReauth } ?: return@launch
            state.value = devicesRepository.list(acc.accountId)
        }
    }

    fun revoke(deviceId: String) {
        viewModelScope.launch {
            val acc = accountRepository.accounts().firstOrNull { !it.needsReauth } ?: return@launch
            devicesRepository.revoke(acc.accountId, deviceId)
            refresh()
        }
    }
}

@Composable
fun DevicesScreen(nav: NavController) {
    val vm: DevicesViewModel = hiltViewModel()
    val state by vm.state.collectAsState()
    val x = LocalDaklyExtraColors.current
    var confirmRevoke by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Icon(
                IconsDakly.close, contentDescription = "Back",
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(50)).clickable { nav.popBackStack() }.padding(9.dp),
            )
            Text(
                "Signed-in devices",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { vm.refresh() }) { Text("Refresh") }
        }

        Text(
            "Changing your password or two-step verification revokes every device key — including this one.",
            style = MaterialTheme.typography.bodySmall,
            color = x.textSecondary,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )

        when (val s = state) {
            null -> Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                androidx.compose.material3.CircularProgressIndicator(Modifier.size(22.dp))
            }
            is DevicesRepository.DevicesState.SessionOnly -> {
                EmptyState(
                    icon = IconsDakly.devices,
                    headline = "Manage devices on your server",
                    explanation = "This Mailflare version doesn't let app credentials read the device list. Manage your sessions from the web app on your server.",
                )
            }
            is DevicesRepository.DevicesState.Error -> EmptyState(
                icon = IconsDakly.errorOutline,
                headline = "Couldn't load devices",
                explanation = s.message,
            )
            is DevicesRepository.DevicesState.Available -> {
                Column(Modifier.padding(20.dp)) {
                    s.devices.forEach { d ->
                        androidx.compose.material3.Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        ) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(d.name ?: "Device", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                    Text(d.platform ?: "Mailflare app key", style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
                                }
                                TextButton(onClick = { confirmRevoke = d.id }) {
                                    Text("Revoke", color = x.error)
                                }
                            }
                        }
                    }
                }
            }
            else -> Unit
        }

        if (confirmRevoke != null) {
            AlertDialog(
                onDismissRequest = { confirmRevoke = null },
                title = { Text("Revoke this device?") },
                text = { Text("It will be signed out immediately. This can't be undone from the app.") },
                confirmButton = {
                    TextButton(onClick = {
                        vm.revoke(confirmRevoke!!)
                        confirmRevoke = null
                    }) { Text("Revoke") }
                },
                dismissButton = { TextButton(onClick = { confirmRevoke = null }) { Text("Cancel") } },
            )
        }
    }
}
