package cfd.invokeil.mail.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import cfd.invokeil.mail.data.repository.AccountRepository
import cfd.invokeil.mail.data.repository.SyncRepository
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.InitialAvatar
import cfd.invokeil.mail.ui.components.SectionLabel
import cfd.invokeil.mail.ui.components.SettingsRow
import cfd.invokeil.mail.ui.navigation.Routes
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Screen 17 — Settings home: account card + grouped sections + Sign out. */
@HiltViewModel
class SettingsHomeViewModel @Inject constructor(
    val accountRepository: AccountRepository,
    private val syncRepository: SyncRepository,
) : ViewModel() {

    val accounts = accountRepository.observeAccounts()
    private val _lastSyncText = MutableStateFlow("Never")
    val lastSyncText: StateFlow<String> = _lastSyncText.asStateFlow()

    init {
        viewModelScope.launch {
            accounts.collectLatestDakly { list ->
                val acc = list.firstOrNull()
                acc?.let { a ->
                    _lastSyncText.value = if (a.lastSyncAt == 0L) "Never"
                    else "Synced ${cfd.invokeil.mail.core.common.TimeFormat.rowTime(a.lastSyncAt).lowercase()}"
                }
            }
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            accountRepository.accounts().firstOrNull { !it.needsReauth }?.let {
                syncRepository.syncNow(it.accountId)
            }
        }
    }

    fun signOut(wipe: Boolean) {
        viewModelScope.launch {
            accountRepository.accounts().firstOrNull()?.let {
                accountRepository.signOut(it, wipe)
            }
        }
    }
}

private suspend fun <T> kotlinx.coroutines.flow.Flow<T>.collectLatestDakly(block: suspend (T) -> Unit) {
    collect { block(it) }
}

@Composable
fun SettingsHomeScreen(nav: NavController) {
    val vm: SettingsHomeViewModel = hiltViewModel()
    val accounts by vm.accounts.collectAsState(emptyList())
    val lastSync by vm.lastSyncText.collectAsState()
    val x = LocalDaklyExtraColors.current
    var showSignOut by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text(
                "Settings",
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        // account card
        accounts.firstOrNull()?.let { account ->
            DaklyCard(Modifier.padding(horizontal = 20.dp)) {
                Row(Modifier.padding(16.dp)) {
                    InitialAvatar(account.displayName, account.email, 44)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(account.displayName, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text(account.email, style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
                        Text(account.serverUrl.removePrefix("https://"), style = MaterialTheme.typography.labelSmall, color = x.textTertiary)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            if (account.needsReauth) "Action needed — sign in again"
                            else if (account.isReadOnly) "Zero-access account (read-only)"
                            else lastSync,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (account.needsReauth) x.warning else x.textSecondary,
                        )
                    }
                }
            }
        }

        SectionLabel("Account")
        SettingsGroup {
            SettingsRow(IconsDakly.person, "Account & identities", "Sending identities, signatures") {
                nav.navigate(Routes.IDENTITIES)
            }
            SettingsRow(IconsDakly.sync, "Sync & storage", "Interval, offline depth, connection test") {
                nav.navigate(Routes.SYNC_STORAGE)
            }
            SettingsRow(IconsDakly.security, "Privacy & security", "App lock, remote images") {
                nav.navigate(Routes.PRIVACY)
            }
            SettingsRow(IconsDakly.devices, "Signed-in devices", "Keys and sessions") {
                nav.navigate(Routes.DEVICES)
            }
        }

        SectionLabel("App")
        SettingsGroup {
            SettingsRow(IconsDakly.notifications, "Notifications", "Per-account control, previews") {
                nav.navigate(Routes.NOTIFICATIONS)
            }
            SettingsRow(IconsDakly.palette, "Appearance", "Theme, accent, density, swipes") {
                nav.navigate(Routes.APPEARANCE)
            }
            SettingsRow(IconsDakly.info, "About & licenses", "Version, open source") {
                nav.navigate(Routes.ABOUT)
            }
        }

        SectionLabel("Platform")
        SettingsGroup {
            SettingsRow(IconsDakly.calendar, "Calendar", "Month + agenda") { nav.navigate(Routes.CALENDAR) }
            SettingsRow(IconsDakly.contacts, "Contacts", "CardDAV address book") { nav.navigate(Routes.CONTACTS) }
            SettingsRow(IconsDakly.dns, "Admin (read-only)", "Server overview with an admin key") { nav.navigate(Routes.ADMIN) }
            SettingsRow(IconsDakly.drive, "Drive", "Upcoming") { nav.navigate(Routes.DRIVE) }
            SettingsRow(IconsDakly.schedule, "Booking", "Upcoming") { nav.navigate(Routes.BOOKING) }
            SettingsRow(IconsDakly.bolt, "AI assistant", "Upcoming") { nav.navigate(Routes.AI) }
        }

        Spacer(Modifier.height(16.dp))
        DaklyCard(Modifier.padding(horizontal = 20.dp)) {
            Column {
                SettingsRow(IconsDakly.logout, "Sign out", "Keep or wipe local data on next screen", destructive = true) {
                    showSignOut = true
                }
            }
        }
        Spacer(Modifier.height(32.dp))
    }

    if (showSignOut) {
        AlertDialog(
            onDismissRequest = { showSignOut = false },
            title = { Text("Sign out?") },
            text = { Text("Your device key is revoked on the server. Choose what to do with the offline mail on this device.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.signOut(wipe = false)
                    showSignOut = false
                    nav.navigate(Routes.WELCOME) { popUpTo(0) { inclusive = true } }
                }) { Text("Keep local data") }
            },
            dismissButton = {
                TextButton(onClick = {
                    vm.signOut(wipe = true)
                    showSignOut = false
                    nav.navigate(Routes.WELCOME) { popUpTo(0) { inclusive = true } }
                }) { Text("Wipe local data", color = x.error) }
            },
        )
    }
}

@Composable
private fun SettingsGroup(content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        DaklyCard { Column { content() } }
    }
}
