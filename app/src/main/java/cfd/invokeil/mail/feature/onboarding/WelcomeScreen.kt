package cfd.invokeil.mail.feature.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cfd.invokeil.mail.R
import cfd.invokeil.mail.ui.components.GradientPrimaryButton
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.SecondaryButton
import cfd.invokeil.mail.ui.components.TextButtonDakly
import cfd.invokeil.mail.ui.navigation.Routes
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors

/** Screen 02 — Onboarding welcome: exact Stitch layout, one obvious action. */
@Composable
fun WelcomeScreen(nav: NavController) {
    val x = LocalDaklyExtraColors.current
    var showHero by remember { mutableStateOf(false) }
    var showFeatures by remember { mutableStateOf(false) }
    var showCta by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        showHero = true
        delay(120)
        showFeatures = true
        delay(140)
        showCta = true
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(48.dp))
        // brand mark: the exact mail-icon.svg converted 1:1
        Image(
            painter = painterResource(R.drawable.ic_dakly_logo),
            contentDescription = "Dakly",
            modifier = Modifier.size(88.dp),
        )
        Spacer(Modifier.height(14.dp))
        Text(
            "Dakly",
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Text(
            "Private mail, built for fast triage.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(32.dp))

        AnimatedVisibility(
            visible = showFeatures,
            enter = fadeIn(tween(380)) + slideInVertically(tween(380)) { it / 6 },
        ) {
            Column {
                ValueRow(IconsDakly.cloudOff, "Offline-first", "Encrypted local mailbox cache lets you read threads, search headers, and queue replies anywhere.")
                ValueRow(IconsDakly.bolt, "Fast triage", "One-handed swipe actions, unread focus, and instant batch archiving designed for zero inbox drag.")
                ValueRow(IconsDakly.dns, "Your server, your mail", "Direct TLS connection to your own Mailflare host using local background sync — never proxied.")
            }
        }

        Spacer(Modifier.height(36.dp))
        AnimatedVisibility(
            visible = showCta,
            enter = fadeIn(tween(380)) + slideInVertically(tween(380)) { it / 5 },
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                GradientPrimaryButton("Get started") { nav.navigate(Routes.SERVER_SETUP) }
                Spacer(Modifier.height(12.dp))
                SecondaryButton("I have an app password") { nav.navigate(Routes.SERVER_SETUP) }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "An unofficial, open-source client for self-hosted Mailflare servers.",
            style = MaterialTheme.typography.bodySmall,
            color = x.textSecondary,
        )
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun ValueRow(icon: ImageVector, title: String, body: String) {
    val x = LocalDaklyExtraColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(x.accentContainerTint),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.material3.Icon(icon, contentDescription = null, tint = x.accentSolid, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
            Spacer(Modifier.height(2.dp))
            Text(body, style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
        }
    }
}
