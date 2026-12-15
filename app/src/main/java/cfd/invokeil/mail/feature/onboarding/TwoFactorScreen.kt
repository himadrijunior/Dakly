package cfd.invokeil.mail.feature.onboarding

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import cfd.invokeil.mail.ui.components.GradientPrimaryButton
import cfd.invokeil.mail.ui.components.OtpBoxes
import cfd.invokeil.mail.ui.components.TextButtonDakly
import cfd.invokeil.mail.ui.navigation.Routes
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors

/** Screen 05 — Two-factor: 6-box code, auto-submit, honest errors. */
@Composable
fun TwoFactorScreen(nav: NavController, vm: OnboardingViewModel) {
    val state by vm.state.collectAsState()
    val x = LocalDaklyExtraColors.current
    var code by remember { mutableStateOf("") }
    var shake by remember { mutableStateOf(0) }
    val shakeOffset by animateFloatAsState(
        targetValue = if (shake % 2 == 0) 0f else 8f,
        animationSpec = tween(60),
        label = "otpShake",
    )

    LaunchedEffect(state.signInError) {
        if (state.signInError != null) {
            shake++
            code = ""
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(48.dp))
        Text("Step 3 of 3", style = MaterialTheme.typography.labelMedium, color = x.textSecondary)
        Spacer(Modifier.height(8.dp))
        Text(
            "Two-factor verification",
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Enter the 6-digit code from your authenticator app for ${state.email.ifBlank { "your account" }}.",
            style = MaterialTheme.typography.bodyMedium,
            color = x.textSecondary,
        )
        Spacer(Modifier.height(32.dp))
        Box(Modifier.offset(x = shakeOffset.dp)) {
            OtpBoxes(
                code = code,
                onCodeChange = { code = it },
                onComplete = { c ->
                    vm.verifyCode(
                        c,
                        onSuccess = { nav.navigate(Routes.FIRST_SYNC) { popUpTo(Routes.WELCOME) { inclusive = true } } },
                        onZeroAccess = { nav.navigate(Routes.ZERO_ACCESS) },
                    )
                },
                error = state.signInError != null,
            )
        }
        if (state.signInError != null) {
            Spacer(Modifier.height(14.dp))
            Text(state.signInError ?: "", style = MaterialTheme.typography.bodySmall, color = x.error)
        }
        Spacer(Modifier.height(24.dp))
        if (state.busy) {
            androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
        }
        Spacer(Modifier.height(28.dp))
        TextButtonDakly("Didn't get a prompt? Use a backup code") {
            // Backup codes complete the same challenge; the entry is the code above.
        }
        Spacer(Modifier.height(24.dp))
        TextButtonDakly("Back to sign in", destructive = false) {
            nav.popBackStack()
        }
        Spacer(Modifier.height(32.dp))
    }
}
