package cfd.invokeil.mail.feature.zeroaccess

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import cfd.invokeil.mail.data.local.AccountEntity
import cfd.invokeil.mail.data.repository.AccountRepository
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.GradientPrimaryButton
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.SecondaryButton
import cfd.invokeil.mail.ui.components.SettingsHeader
import cfd.invokeil.mail.ui.navigation.Routes
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Screen 23 — Zero-access encrypted account. Honest locked state: Dakly v1
 * cannot unlock end-to-end-encrypted (zero-access) accounts. No fake unlock
 * form, no invented passphrase API. What still works is stated truthfully.
 */
@HiltViewModel
class ZeroAccessViewModel @Inject constructor(
    accountRepository: AccountRepository,
) : ViewModel() {
    val account: StateFlow<List<AccountEntity>> =
        accountRepository.observeAccounts()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
}

@Composable
fun ZeroAccessScreen(nav: NavController) {
    val vm: ZeroAccessViewModel = hiltViewModel()
    val account by vm.account.collectAsState()
    val x = LocalDaklyExtraColors.current
    val acc = account.firstOrNull { it.isReadOnly }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        SettingsHeader("Zero-access account", onBack = { nav.popBackStack() })

        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            DaklyCard {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(32.dp))
                            .background(x.accentContainerTint),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(IconsDakly.lock, contentDescription = null, tint = x.accentSolid, modifier = Modifier.size(30.dp))
                    }
                    Spacer(Modifier.height(16.dp))
                    Text("Mailbox is encrypted", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${acc?.serverUrl?.removePrefix("https://") ?: "Your server"} stores this mailbox end-to-end encrypted. Dakly v1 can't unlock it yet — full zero-access support is coming.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = x.textSecondary,
                    )
                }
            }

            DaklyCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Status(IconsDakly.cloudDone, "Works right now", "Previously synced headers and cached threads on this device", true)
                    Status(IconsDakly.lock, "Locked until support ships", "Decrypting new mail, attachments and sending from this account", false)
                }
            }

            GradientPrimaryButton("Use a different account") {
                nav.navigate(Routes.SERVER_SETUP) { launchSingleTop = true }
            }
            SecondaryButton("Back to my mail") {
                nav.popBackStack()
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Status(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String, positive: Boolean) {
    val x = LocalDaklyExtraColors.current
    Row(verticalAlignment = Alignment.Top) {
        Icon(icon, contentDescription = null, tint = if (positive) x.success else x.textTertiary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(body, style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
        }
    }
}
