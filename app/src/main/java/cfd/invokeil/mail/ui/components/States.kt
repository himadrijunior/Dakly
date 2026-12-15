package cfd.invokeil.mail.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors

/**
 * State patterns (§4.12 / screen 24): empty, offline banner, error card,
 * not-enabled-on-this-server, skeleton shimmer. Icons only — no mascots, no
 * confetti. One clear action per state.
 */

/** Empty state: centered icon, headline, one-line explanation, one action. */
@Composable
fun EmptyState(
    icon: ImageVector,
    headline: String,
    explanation: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val x = LocalDaklyExtraColors.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
    ) {
        Icon(icon, contentDescription = null, tint = x.textTertiary, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(16.dp))
        Text(headline, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(6.dp))
        Text(
            explanation,
            style = MaterialTheme.typography.bodyMedium,
            color = x.textSecondary,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(20.dp))
            TextButtonDakly(actionLabel, onClick = onAction)
        }
    }
}

/** Quiet offline banner under the top bar (§4.12). */
@Composable
fun OfflineBanner(visible: Boolean) {
    val x = LocalDaklyExtraColors.current
    if (!visible) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(x.surfaceSunken)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Icon(IconsDakly.cloudOff, contentDescription = null, tint = x.textSecondary, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            "You're offline — changes will sync later",
            style = MaterialTheme.typography.labelMedium,
            color = x.textSecondary,
        )
    }
}

/** Re-auth banner (flow 8): sign-in expired; mail stays readable; tap to re-auth. */
@Composable
fun ReAuthBanner(visible: Boolean, onSignIn: () -> Unit) {
    val x = LocalDaklyExtraColors.current
    if (!visible) return
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(x.warning.copy(alpha = 0.10f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Icon(IconsDakly.lock, contentDescription = null, tint = x.warning, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            "Sign-in expired. Your mail stays available.",
            style = MaterialTheme.typography.labelMedium,
            color = x.warning,
            modifier = Modifier.weight(1f),
        )
        Text(
            "Sign in",
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            ),
            color = x.warning,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .clickable { onSignIn() }
                .padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

/** Inline error card with retry (§4.12). */
@Composable
fun ErrorCard(message: String, onRetry: () -> Unit) {
    val x = LocalDaklyExtraColors.current
    DaklyCard(Modifier.padding(horizontal = 20.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(16.dp),
        ) {
            Icon(IconsDakly.errorOutline, contentDescription = null, tint = x.error, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            TextButtonDakly("Retry", onClick = onRetry)
        }
    }
}

/** "Not enabled on this server" (§4.12) — used by calendar/contacts/drive/etc. */
@Composable
fun NotEnabledState(feature: String, explanation: String, onLearnMore: (() -> Unit)? = null) {
    EmptyState(
        icon = IconsDakly.dns,
        headline = "$feature isn't enabled on this server",
        explanation = explanation,
        actionLabel = if (onLearnMore != null) "Learn more" else null,
        onAction = onLearnMore,
    )
}

/** Upcoming (owner decision #4): designed UI, honestly disabled. */
@Composable
fun UpcomingState(feature: String, explanation: String) {
    val x = LocalDaklyExtraColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(x.accentContainerTint),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "Upcoming",
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
            ),
            color = x.accentSolid,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
    EmptyState(
        icon = IconsDakly.schedule,
        headline = "$feature is coming",
        explanation = explanation,
    )
}

/** Skeleton shimmer rows for first load (§4.12). */
@Composable
fun InboxSkeleton(rows: Int = 6) {
    val x = LocalDaklyExtraColors.current
    Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(rows) {
            DaklyCard {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(50)).background(x.surfaceSunken))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.fillMaxWidth(0.55f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(x.surfaceSunken))
                        Box(Modifier.fillMaxWidth(0.9f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(x.surfaceSunken))
                        Box(Modifier.fillMaxWidth(0.7f).height(12.dp).clip(RoundedCornerShape(6.dp)).background(x.surfaceSunken))
                    }
                }
            }
        }
    }
}
