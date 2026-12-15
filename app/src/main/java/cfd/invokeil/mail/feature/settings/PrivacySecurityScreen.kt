package cfd.invokeil.mail.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import cfd.invokeil.mail.core.datastore.GeneralSettingsRepository
import cfd.invokeil.mail.core.datastore.ImagesPolicy
import cfd.invokeil.mail.core.security.AppLockManager
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.DaklySegmented
import cfd.invokeil.mail.ui.components.DaklySwitch
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.SectionLabel
import cfd.invokeil.mail.ui.components.SettingsHeader
import cfd.invokeil.mail.ui.components.SettingsRow
import cfd.invokeil.mail.ui.navigation.Routes
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Screen 20 — Privacy & security: app lock (biometric via system), remote
 * image policy + per-sender exceptions, honest tracker/credential notes,
 * devices link. All toggles immediate (no Apply).
 */
@HiltViewModel
class PrivacySecurityViewModel @Inject constructor(
    private val generalSettings: GeneralSettingsRepository,
    val appLockManager: AppLockManager,
) : ViewModel() {
    val settings = generalSettings.settings

    fun setAppLock(enabled: Boolean) = viewModelScope.launch {
        generalSettings.update { it.copy(appLockEnabled = enabled) }
    }

    fun setImagesPolicy(policy: ImagesPolicy) = viewModelScope.launch {
        generalSettings.update { it.copy(remoteImagesPolicy = policy) }
    }

    fun removeSenderException(sender: String) = viewModelScope.launch {
        generalSettings.update { it.copy(imagesAlwaysFrom = it.imagesAlwaysFrom - sender) }
    }
}

@Composable
fun PrivacySecurityScreen(nav: NavController) {
    val vm: PrivacySecurityViewModel = hiltViewModel()
    val settings by vm.settings.collectAsState()
    val x = LocalDaklyExtraColors.current
    val activity = androidx.compose.ui.platform.LocalContext.current as? FragmentActivity
    val biometricReady = rememberBiometricReady(vm.appLockManager, activity)

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        SettingsHeader("Privacy and security", onBack = { nav.popBackStack() }, subtitle = "On-device protections · Zero telemetry")

        SectionLabel("Access control")
        Column(Modifier.padding(horizontal = 20.dp)) {
            DaklyCard {
                Column {
                    SettingsRow(
                        icon = IconsDakly.lock,
                        title = "App lock & biometrics",
                        description = "Require fingerprint or device PIN on launch",
                        trailing = { DaklySwitch(settings.appLockEnabled) { vm.setAppLock(it) } },
                    )
                    if (settings.appLockEnabled && !biometricReady) {
                        Text(
                            "No biometric is enrolled on this device. Dakly falls back to your device PIN/lock screen.",
                            style = MaterialTheme.typography.bodySmall,
                            color = x.warning,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }

        SectionLabel("Tracker & content defense")
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DaklyCard {
                Column(Modifier.padding(16.dp)) {
                    Text("Remote images", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Remote images are the tracking mechanism in email. Blocking them is the privacy control.",
                        style = MaterialTheme.typography.bodySmall,
                        color = x.textSecondary,
                    )
                    Spacer(Modifier.height(12.dp))
                    DaklySegmented(
                        options = listOf("Block", "Ask", "Load"),
                        selected = when (settings.remoteImagesPolicy) {
                            ImagesPolicy.BLOCK -> 0
                            ImagesPolicy.ASK -> 1
                            ImagesPolicy.LOAD -> 2
                        },
                    ) { idx -> vm.setImagesPolicy(ImagesPolicy.entries[idx]) }
                }
            }
            if (settings.imagesAlwaysFrom.isNotEmpty()) {
                DaklyCard {
                    Column(Modifier.padding(16.dp)) {
                        Text("Always load images from", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.height(8.dp))
                        settings.imagesAlwaysFrom.sorted().forEach { sender ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .padding(vertical = 6.dp),
                            ) {
                                Text(sender, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                                Text(
                                    "Remove",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = x.error,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { vm.removeSenderException(sender) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        SectionLabel("Credentials")
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DaklyCard {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                    androidx.compose.material3.Icon(
                        IconsDakly.security,
                        contentDescription = null,
                        tint = x.accentSolid,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Your device key is encrypted with Android Keystore. Dakly never stores your password, sends no telemetry, and never proxies your mail through third parties.",
                        style = MaterialTheme.typography.bodySmall,
                        color = x.textSecondary,
                    )
                }
            }
            DaklyCard {
                SettingsRow(IconsDakly.devices, "Signed-in devices", "Keys and sessions on your server") {
                    nav.navigate(Routes.DEVICES)
                }
            }
            DaklyCard {
                SettingsRow(IconsDakly.key, "Sign out everywhere", "Changing your password on the server revokes all device keys — including Dakly's") {
                    nav.navigate(Routes.DEVICES)
                }
            }
        }

        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun rememberBiometricReady(manager: AppLockManager, activity: FragmentActivity?): Boolean {
    return androidx.compose.runtime.remember(activity) {
        activity != null && manager.canAuthenticate(activity)
    }
}
