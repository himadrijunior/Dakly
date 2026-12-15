package cfd.invokeil.mail.feature.drive

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import cfd.invokeil.mail.ui.components.BlackPillNav
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.NavTab
import cfd.invokeil.mail.ui.components.SecondaryButton
import cfd.invokeil.mail.ui.components.SectionLabel
import cfd.invokeil.mail.ui.components.SettingsHeader
import cfd.invokeil.mail.ui.components.UpcomingState
import cfd.invokeil.mail.ui.navigation.Routes
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors

/**
 * Screen 29 — Drive files (Stitch-matched layout, honest upcoming state until
 * Mailflare exposes an app-facing Drive / WebDAV API).
 */
@Composable
fun DriveScreen(nav: NavController) {
    val x = LocalDaklyExtraColors.current

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Drive",
                            style = MaterialTheme.typography.displayMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(50))
                                .background(x.smartPillBg)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text("Upcoming", style = MaterialTheme.typography.labelSmall, color = x.smartPillText)
                        }
                    }
                    Text(
                        "WebDAV · Server storage",
                        style = MaterialTheme.typography.bodySmall,
                        color = x.textSecondary,
                    )
                }
                Box(
                    Modifier
                        .alpha(0.45f)
                        .clip(RoundedCornerShape(50))
                        .background(x.surfaceSunken)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(IconsDakly.attach, contentDescription = null, tint = x.textSecondary, modifier = Modifier.size(16.dp))
                        Text("Upload", style = MaterialTheme.typography.labelMedium, color = x.textSecondary)
                    }
                }
            }

            UpcomingState(
                "Upcoming — not enabled on this server yet",
                "Drive browsing and uploads will activate once Mailflare exposes an app-facing Drive / WebDAV API. Files stay on your server.",
            )

            SectionLabel("Server storage")
            DaklyCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Storage quota", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        Text("— / — GB", style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
                    }
                    LinearProgressIndicator(
                        progress = { 0f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        color = x.accentSolid,
                        trackColor = x.surfaceSunken,
                    )
                }
            }

            SectionLabel("Folders & Files")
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
                        Icon(IconsDakly.drive, contentDescription = null, tint = x.textSecondary, modifier = Modifier.size(22.dp))
                    }
                    Text(
                        "Preview unavailable",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        "Folders, PDFs, and shared links will appear here once Drive API support lands.",
                        style = MaterialTheme.typography.bodySmall,
                        color = x.textSecondary,
                    )
                }
            }
        }

        Box(
            Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(start = 20.dp, bottom = 16.dp),
        ) {
            BlackPillNav(
                selected = NavTab.DRIVE,
                unreadCount = 0,
                onSelect = { tab ->
                    when (tab) {
                        NavTab.MAIL -> nav.navigate(Routes.INBOX) { popUpTo(Routes.INBOX) { inclusive = true } }
                        NavTab.CALENDAR -> nav.navigate(Routes.CALENDAR)
                        NavTab.DRIVE -> Unit
                        NavTab.MORE -> nav.navigate(Routes.SETTINGS)
                    }
                },
            )
        }
    }
}

/**
 * Screen 30 — Drive file detail (Stitch-matched layout, honest disabled controls).
 */
@Composable
fun DriveFileDetailScreen(nav: NavController, fileId: String) {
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
            title = fileId.ifBlank { "Drive file" },
            onBack = { nav.popBackStack() },
            subtitle = "Upcoming · Drive preview disabled",
        )

        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            UpcomingState(
                "Upcoming — not enabled on this server yet",
                "Drive sharing, link revocation, and remote downloads are disabled until your server enables WebDAV Drive.",
            )

            DaklyCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Modified", style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
                        Text("—", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
                    }
                    HorizontalDivider(color = x.divider)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Share link", style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
                        Text("Disabled", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = x.textSecondary)
                    }
                    HorizontalDivider(color = x.divider)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Access", style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
                        Text("Disabled", style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
                    }
                }
            }

            Box(Modifier.alpha(0.45f)) {
                SecondaryButton("Download", enabled = false) { }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
