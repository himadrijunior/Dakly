package cfd.invokeil.mail.feature.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.DaklyTextField
import cfd.invokeil.mail.ui.components.GradientPrimaryButton
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.TextButtonDakly
import cfd.invokeil.mail.ui.navigation.Routes
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors

/** Screen 03 — Server Setup: user-typed URL (owner decision #1), never prefilled. */
@Composable
fun ServerSetupScreen(nav: NavController, vm: OnboardingViewModel) {
    val state by vm.state.collectAsState()
    val x = LocalDaklyExtraColors.current
    var url by remember(state.serverUrl) { mutableStateOf(state.serverUrl) }
    var advancedOpen by remember { mutableStateOf(false) }
    var appPasswordUser by remember { mutableStateOf("") }
    var appPassword by remember { mutableStateOf("") }
    var importedKey by remember { mutableStateOf("") }
    var importedEmail by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Text("Step 1 of 3", style = MaterialTheme.typography.labelMedium, color = x.textSecondary)
        Spacer(Modifier.height(8.dp))
        Text(
            "Connect your server",
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Enter your self-hosted Mailflare address. Dakly connects directly over TLS.",
            style = MaterialTheme.typography.bodyMedium,
            color = x.textSecondary,
        )
        Spacer(Modifier.height(24.dp))
        DaklyTextField(
            label = "Mailflare server URL",
            value = url,
            onValueChange = { url = it },
            placeholder = "mail.example.com",
            leadingIcon = IconsDakly.dns,
            error = state.serverError,
        )
        Spacer(Modifier.height(14.dp))
        when {
            state.checking -> {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp)) {
                    androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Checking…", style = MaterialTheme.typography.labelMedium, color = x.textSecondary)
                }
            }
            state.serverChecked && state.isMailflare && state.serverError == null -> {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp)) {
                    Icon(IconsDakly.cloudDone, contentDescription = null, tint = x.success, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Mailflare server found", style = MaterialTheme.typography.labelMedium, color = x.success)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Direct connection · No third-party proxy",
                    style = MaterialTheme.typography.bodySmall,
                    color = x.textSecondary,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        // advanced section
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable { advancedOpen = !advancedOpen }
                .padding(vertical = 8.dp, horizontal = 4.dp),
        ) {
            Icon(IconsDakly.key, contentDescription = null, tint = x.textSecondary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Advanced: App-password or API key", style = MaterialTheme.typography.labelLarge, color = x.textSecondary)
        }
        if (advancedOpen) {
            Spacer(Modifier.height(6.dp))
            Text(
                "If your account uses hardware keys or you prefer a dedicated credential, sign in with an app-password or import a jmap-scoped API key from your server settings.",
                style = MaterialTheme.typography.bodySmall,
                color = x.textSecondary,
            )
            Spacer(Modifier.height(12.dp))
            DaklyTextField("Email address (for API key)", importedEmail, { importedEmail = it })
            Spacer(Modifier.height(8.dp))
            DaklyTextField("API key (jmap scope)", importedKey, { importedKey = it })
            Spacer(Modifier.height(10.dp))
            TextButtonDakly("Import API key") {
                if (url.isNotBlank()) {
                    vm.update { it.copy(serverUrl = cfd.invokeil.mail.core.common.UrlNormalizer.normalize(url).url) }
                    // The email is stored as the account address — a blank one would
                    // break account rendering downstream. Surface an honest error.
                    vm.signInImportedKey(
                        importedEmail.takeIf { it.contains("@") } ?: "",
                        importedKey,
                        { nav.navigate(Routes.FIRST_SYNC) },
                        { nav.navigate(Routes.ZERO_ACCESS) },
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            DaklyTextField("App-password username", appPasswordUser, { appPasswordUser = it })
            Spacer(Modifier.height(8.dp))
            DaklyTextField("App-password", appPassword, { appPassword = it }, password = true)
            Spacer(Modifier.height(10.dp))
            TextButtonDakly("Use app password") {
                if (url.isNotBlank()) {
                    vm.update { it.copy(serverUrl = cfd.invokeil.mail.core.common.UrlNormalizer.normalize(url).url) }
                    vm.signInAppPassword(appPasswordUser, appPassword, { nav.navigate(Routes.FIRST_SYNC) }, { nav.navigate(Routes.ZERO_ACCESS) })
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        GradientPrimaryButton(
            text = "Continue",
            enabled = state.serverChecked && state.serverError == null || url.isNotBlank(),
            loading = state.checking,
        ) {
            vm.checkServer(url)
            if (state.serverChecked || url.isNotBlank()) {
                // validation errors surface inline; only proceed when verified
            }
        }
        // Continue flows to sign-in once verified — driven by observed state below.
        if (state.serverChecked && state.serverError == null && state.isMailflare) {
            LaunchedVerified(nav)
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun LaunchedVerified(nav: NavController) {
    androidx.compose.runtime.LaunchedEffect(Unit) {
        // single-shot: push sign-in when the server is verified
        nav.navigate(Routes.SIGN_IN) { launchSingleTop = true }
    }
}
