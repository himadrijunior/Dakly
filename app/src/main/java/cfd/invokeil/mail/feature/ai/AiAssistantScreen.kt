package cfd.invokeil.mail.feature.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.SectionLabel
import cfd.invokeil.mail.ui.components.SettingsHeader
import cfd.invokeil.mail.ui.components.UpcomingState
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors

/**
 * Screen 33 — Mail assistant (Stitch-matched layout, honest upcoming state
 * until Mailflare exposes a mobile AI / Personal MCP endpoint).
 */
@Composable
fun AiAssistantScreen(nav: NavController) {
    val x = LocalDaklyExtraColors.current

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        SettingsHeader(
            title = "Mail assistant",
            onBack = { nav.popBackStack() },
            subtitle = "On-device · Server endpoint · Upcoming",
        )

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            UpcomingState(
                "Upcoming — not enabled on this server yet",
                "Assistant summaries, thread actions, and prompt input are disabled until your server enables an app-facing AI endpoint. Nothing leaves your server.",
            )

            DaklyCard {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(x.surfaceSunken),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = x.textSecondary, modifier = Modifier.size(22.dp))
                    }
                    Text(
                        "Preview unavailable",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        "Once connected to your Mailflare AI endpoint, thread summaries and draft helpers will appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = x.textSecondary,
                    )
                }
            }

            SectionLabel("Suggested prompts (disabled)")
            Column(
                modifier = Modifier.alpha(0.5f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("Summarize unread mail", "List unread attachments").forEach { prompt ->
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(prompt, style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
                    }
                }
            }
        }

        // Disabled prompt bar at bottom matching Stitch screen 33
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .alpha(0.55f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    "Ask Mail assistant… (disabled)",
                    style = MaterialTheme.typography.bodyMedium,
                    color = x.textTertiary,
                )
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(x.surfaceSunken),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.ArrowUpward, contentDescription = "Send", tint = x.textSecondary, modifier = Modifier.size(20.dp))
            }
        }
    }
}
