package cfd.invokeil.mail.feature.onboarding

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cfd.invokeil.mail.ui.components.AnimatedDaklyLoader
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.GradientPrimaryButton
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.navigation.Routes
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors

/**
 * Screen 06 — First Sync: the animated dakly-loader (real asset), real depth
 * cards (7 days / 30 days / All — owner decision #2, mapped to engine depth),
 * real progress counts. "Start reading mail" never blocks on full upkeep.
 */
@Composable
fun FirstSyncScreen(nav: NavController, vm: OnboardingViewModel) {
    val state by vm.state.collectAsState()
    val x = LocalDaklyExtraColors.current

    androidx.compose.runtime.LaunchedEffect(state.account?.accountId) {
        if (state.account != null && !state.firstSyncDone && !state.busy) {
            vm.firstSync(onDone = { /* enter button enables */ })
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(28.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(IconsDakly.dns, contentDescription = null, tint = x.textSecondary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                state.serverUrl.removePrefix("https://"),
                style = MaterialTheme.typography.labelMedium,
                color = x.textSecondary,
            )
        }
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(IconsDakly.cloudDone, contentDescription = null, tint = x.accentSolid, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "Offline-ready",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "First sync",
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Choose how much mail Dakly keeps encrypted on your device for instant offline search and triage.",
            style = MaterialTheme.typography.bodyMedium,
            color = x.textSecondary,
        )
        Spacer(Modifier.height(24.dp))

        // Depth cards — Stitch day labels mapped to engine cutoffs (7/30/All).
        DepthCard(
            title = "7 days",
            subtitle = "The last week of mail, cached offline",
            selected = state.depthChoice == 7,
        ) { vm.chooseDepth(7) }
        Spacer(Modifier.height(10.dp))
        DepthCard(
            title = "30 days",
            subtitle = "A month of mail — the balanced default",
            selected = state.depthChoice == 30,
        ) { vm.chooseDepth(30) }
        Spacer(Modifier.height(10.dp))
        DepthCard(
            title = "All mail",
            subtitle = "Everything, progressively cached in the background",
            selected = state.depthChoice == -1,
        ) { vm.chooseDepth(-1) }
        Spacer(Modifier.height(28.dp))

        // Live progress with the real animated loader (dakly-loader.svg)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            AnimatedDaklyLoader(sizeDp = 64)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (state.firstSyncDone) "Inbox is offline-ready" else "Syncing local vault…",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(6.dp))
                // real counts
                Row(Modifier.fillMaxWidth()) {
                    StatCell("Mailboxes", state.mailboxesFound.toString())
                    StatCell("Messages", state.messagesSynced.toString())
                }
            }
        }
        Spacer(Modifier.height(28.dp))

        GradientPrimaryButton(
            text = if (state.firstSyncDone) "Open inbox" else "Start reading mail",
            enabled = true,
        ) {
            nav.navigate(Routes.INBOX) {
                popUpTo(Routes.WELCOME) { inclusive = true }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "Older mail continues to cache in the background — you never wait on it.",
            style = MaterialTheme.typography.bodySmall,
            color = x.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun DepthCard(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    val x = LocalDaklyExtraColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) x.accentContainerTint else MaterialTheme.colorScheme.surface)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onBackground)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
        }
        if (selected) {
            Icon(IconsDakly.copy, contentDescription = "Selected", tint = x.accentSolid, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun RowScope.StatCell(label: String, value: String) {
    Column(Modifier.weight(1f)) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
        Text(label, style = MaterialTheme.typography.labelMedium, color = LocalDaklyExtraColors.current.textSecondary)
    }
}
