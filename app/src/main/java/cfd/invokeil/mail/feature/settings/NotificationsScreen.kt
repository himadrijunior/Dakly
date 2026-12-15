package cfd.invokeil.mail.feature.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import android.Manifest
import android.content.pm.PackageManager
import cfd.invokeil.mail.core.datastore.GeneralSettingsRepository
import cfd.invokeil.mail.core.datastore.NotifyPreview
import cfd.invokeil.mail.core.datastore.NotifyScope
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.DaklySegmented
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.SectionLabel
import cfd.invokeil.mail.ui.components.SettingsHeader
import cfd.invokeil.mail.ui.components.SettingsRow
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Screen 34 — Notifications: local, sync-based alerts only (v1 has no push —
 * Mailflare exposes APNs only; that is stated honestly here). Preview
 * privacy and per-scope control apply immediately.
 */
@HiltViewModel
class NotificationsViewModel @Inject constructor(
    private val generalSettings: GeneralSettingsRepository,
) : ViewModel() {
    val settings = generalSettings.settings

    fun setEnabled(b: Boolean) = viewModelScope.launch {
        generalSettings.update { it.copy(notifyEnabled = b) }
    }

    fun setScope(scope: NotifyScope) = viewModelScope.launch {
        generalSettings.update { it.copy(notifyFor = scope) }
    }

    fun setPreview(preview: NotifyPreview) = viewModelScope.launch {
        generalSettings.update { it.copy(notifyPreview = preview) }
    }
}

@Composable
fun NotificationsScreen(nav: NavController) {
    val vm: NotificationsViewModel = hiltViewModel()
    val settings by vm.settings.collectAsState()
    val x = LocalDaklyExtraColors.current
    val context = LocalContext.current
    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
    val hasPermission = granted == PackageManager.PERMISSION_GRANTED || android.os.Build.VERSION.SDK_INT < 33

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        SettingsHeader("Notifications", onBack = { nav.popBackStack() }, subtitle = "Local background sync alerts")

        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            DaklyCard {
                Row(Modifier.padding(16.dp)) {
                    androidx.compose.material3.Icon(
                        IconsDakly.sync,
                        contentDescription = null,
                        tint = x.accentSolid,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Alerts are generated locally on-device when Dakly syncs with your server — no Firebase, no third-party push relays. While the app is open, new mail appears instantly; in the background it follows the sync interval (15-minute minimum).",
                        style = MaterialTheme.typography.bodySmall,
                        color = x.textSecondary,
                    )
                }
            }

            if (!hasPermission) {
                DaklyCard {
                    SettingsRow(
                        IconsDakly.notifications,
                        "Allow notifications",
                        "Android needs your permission to show mail alerts",
                    ) {
                        runCatching { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)) }
                    }
                }
            }

            DaklyCard {
                SettingsRow(
                    icon = IconsDakly.notifications,
                    title = "New mail alerts",
                    description = "Per-account alerts while syncing",
                    trailing = { cfd.invokeil.mail.ui.components.DaklySwitch(settings.notifyEnabled) { vm.setEnabled(it) } },
                )
            }

            DaklyCard {
                Column(Modifier.padding(16.dp)) {
                    Text("Notify for", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(12.dp))
                    DaklySegmented(
                        options = listOf("All mail", "Priority only", "None"),
                        selected = when (settings.notifyFor) {
                            NotifyScope.ALL -> 0
                            NotifyScope.PRIORITY -> 1
                            NotifyScope.NONE -> 2
                        },
                    ) { idx -> vm.setScope(NotifyScope.entries[idx]) }
                }
            }

            DaklyCard {
                Column(Modifier.padding(16.dp)) {
                    Text("Preview privacy", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text("What the notification shows on your lock screen.", style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
                    Spacer(Modifier.height(12.dp))
                    DaklySegmented(
                        options = listOf("Sender + subject", "Sender only", "New mail"),
                        selected = when (settings.notifyPreview) {
                            NotifyPreview.SENDER_SUBJECT -> 0
                            NotifyPreview.SENDER_ONLY -> 1
                            NotifyPreview.NONE -> 2
                        },
                    ) { idx -> vm.setPreview(NotifyPreview.entries[idx]) }
                }
            }

            DaklyCard {
                SettingsRow(
                    IconsDakly.settings,
                    "System sound & vibration",
                    "Open Android's per-app channel settings",
                ) {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}
