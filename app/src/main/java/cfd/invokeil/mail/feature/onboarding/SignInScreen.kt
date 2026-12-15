package cfd.invokeil.mail.feature.onboarding

import androidx.compose.foundation.background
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

/** Screen 04 — Sign in: email + password → POST /api/auth/device. */
@Composable
fun SignInScreen(nav: NavController, vm: OnboardingViewModel) {
    val state by vm.state.collectAsState()
    val x = LocalDaklyExtraColors.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Text("Step 2 of 3", style = MaterialTheme.typography.labelMedium, color = x.textSecondary)
        Spacer(Modifier.height(8.dp))
        Text(
            "Sign in to your mailbox",
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(16.dp))
        // server chip (changeable)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(x.surfaceSunken)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            androidx.compose.material3.Icon(IconsDakly.dns, contentDescription = null, tint = x.textSecondary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                state.serverUrl.removePrefix("https://").removePrefix("http://"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(10.dp))
            TextButtonDakly("Change") { nav.popBackStack(Routes.SERVER_SETUP, inclusive = false) }
        }
        Spacer(Modifier.height(24.dp))
        DaklyTextField(
            label = "Email address",
            value = state.email,
            onValueChange = { vm.update { s -> s.copy(email = it) } },
            placeholder = "you@example.com",
            leadingIcon = IconsDakly.mail,
            error = state.signInError,
        )
        Spacer(Modifier.height(12.dp))
        DaklyTextField(
            label = "Password",
            value = state.password,
            onValueChange = { vm.update { s -> s.copy(password = it) } },
            placeholder = "••••••••",
            password = true,
            leadingIcon = IconsDakly.lock,
        )
        Spacer(Modifier.height(20.dp))
        GradientPrimaryButton(
            text = "Sign in",
            loading = state.busy,
        ) {
            vm.signInPassword(
                onMfa = { nav.navigate(Routes.TWO_FACTOR) },
                onSuccess = { nav.navigate(Routes.FIRST_SYNC) },
                onZeroAccess = { nav.navigate(Routes.ZERO_ACCESS) },
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "Your password goes only to your server. Dakly stores a jmap-scoped device key, encrypted on this device — never the password itself.",
            style = MaterialTheme.typography.bodySmall,
            color = x.textSecondary,
        )
        Spacer(Modifier.height(32.dp))
    }
}
