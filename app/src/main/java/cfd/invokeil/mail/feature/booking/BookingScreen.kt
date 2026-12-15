package cfd.invokeil.mail.feature.booking

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.GradientPrimaryButton
import cfd.invokeil.mail.ui.components.SectionLabel
import cfd.invokeil.mail.ui.components.SettingsHeader
import cfd.invokeil.mail.ui.components.UpcomingState
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors

/**
 * Screen 31 — Booking pages (Stitch-matched layout, honest upcoming state until
 * Mailflare exposes an app-facing Booking API).
 */
@Composable
fun BookingScreen(nav: NavController) {
    val x = LocalDaklyExtraColors.current

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        SettingsHeader(
            title = "Booking pages",
            onBack = { nav.popBackStack() },
            subtitle = "Upcoming · Manage on Mailflare web",
        )

        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            UpcomingState(
                "Upcoming — not enabled on this server yet",
                "Booking links, availability toggles, and slot editors will activate once Mailflare exposes a mobile Booking API. Your existing booking pages keep working on the web.",
            )

            SectionLabel("Quick editor · Unavailable")
            DaklyCard {
                Column(
                    Modifier
                        .padding(16.dp)
                        .alpha(0.55f),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "Duration",
                        style = MaterialTheme.typography.labelMedium,
                        color = x.textSecondary,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("15 min", "30 min", "45 min").forEachIndexed { idx, label ->
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (idx == 0) x.accentContainerTint else x.surfaceSunken)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                    color = if (idx == 0) x.onAccentContainerTint else x.textSecondary,
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = x.divider)
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Buffer between slots", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text("— min", style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
                    }
                    GradientPrimaryButton("Save changes", enabled = false) { }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
