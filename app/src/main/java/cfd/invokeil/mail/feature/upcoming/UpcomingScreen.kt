package cfd.invokeil.mail.feature.upcoming

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.SectionLabel
import cfd.invokeil.mail.ui.components.SettingsHeader
import cfd.invokeil.mail.ui.components.UpcomingState
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors

/**
 * Screens 29/30/31/33 — Drive, Drive file detail, Booking pages, AI assistant.
 *
 * These have NO app-facing API on Mailflare today (session-only web routes or
 * not exposed at all). Per the owner's decision the full UI ships as an
 * honest "Upcoming" state — the moment an API exists these screens get real
 * data. Never fake, never scrape session-only routes.
 */
enum class UpcomingKind { DRIVE, BOOKING, AI }

@Composable
fun UpcomingScreen(
    nav: NavController,
    title: String,
    kind: UpcomingKind,
) {
    val x = LocalDaklyExtraColors.current

    val (headline, explanation, detail) = when (kind) {
        UpcomingKind.DRIVE -> Triple(
            "Drive",
            "Mailflare doesn't expose an app-facing Drive API yet. Dakly's Drive UI is designed and waiting; it will browse, preview and share files the day the API ships.",
            "Drive files live on your server, not in Dakly. Nothing is uploaded anywhere.",
        )
        UpcomingKind.BOOKING -> Triple(
            "Booking pages",
            "Mailflare's booking feature is session-only on the web today. The Dakly editor design (durations, availability, public links) is ready and will turn on once an app API exists.",
            "Your existing booking pages keep working on the web.",
        )
        UpcomingKind.AI -> Triple(
            "AI assistant",
            "Mailflare's AI agents have no app-facing API yet. When they do, Dakly will run them against your own server — never a third-party cloud.",
            "Nothing about your mail leaves your server.",
        )
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        SettingsHeader(title, onBack = { nav.popBackStack() })

        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            UpcomingState(headline, explanation)

            SectionLabel("Where it stands")
            DaklyCard {
                Row(Modifier.padding(16.dp)) {
                    Icon(IconsDakly.info, contentDescription = null, tint = x.textSecondary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
                }
            }

            SectionLabel("Track it")
            DaklyCard {
                Text(
                    "Watch the Mailflare repository and the Dakly roadmap for the app-facing APIs.",
                    style = MaterialTheme.typography.bodySmall,
                    color = x.textSecondary,
                    modifier = Modifier.padding(16.dp),
                )
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}
