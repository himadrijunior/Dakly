package cfd.invokeil.mail.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cfd.invokeil.mail.BuildConfig
import cfd.invokeil.mail.R
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.SectionLabel
import cfd.invokeil.mail.ui.components.SettingsHeader
import cfd.invokeil.mail.ui.components.SettingsRow
import cfd.invokeil.mail.ui.components.TextButtonDakly
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors

/**
 * Screen 36 — About & licenses. Identity, version (from build config only),
 * open-source compliance, honest independence note.
 */
@Composable
fun AboutScreen(nav: NavController) {
    val x = LocalDaklyExtraColors.current
    val context = LocalContext.current
    val version = "v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})"

    fun open(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        SettingsHeader("About and licenses", onBack = { nav.popBackStack() })

        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            // Identity card
            DaklyCard {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(
                        painter = painterResource(R.drawable.dakly_logo),
                        contentDescription = "Dakly",
                        modifier = Modifier.size(72.dp),
                        contentScale = ContentScale.Fit,
                    )
                    Spacer(Modifier.height(14.dp))
                    Text("Dakly for Mailflare", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text(version, style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Unofficial open-source client for self-hosted Mailflare servers — a product of Invokeil Tech. Not affiliated with or endorsed by Mailflare.",
                        style = MaterialTheme.typography.bodySmall,
                        color = x.textSecondary,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    )
                }
            }

            SectionLabel("Links")
            DaklyCard {
                Column {
                    SettingsRow(IconsDakly.description, "Source repository", "github.com/himadrijunior/Dakly") { open("https://github.com/himadrijunior/Dakly") }
                    SettingsRow(IconsDakly.dns, "Upstream server", "github.com/hieunc229/mailflare") { open("https://github.com/hieunc229/mailflare") }
                    SettingsRow(IconsDakly.info, "Report an issue", "github.com/himadrijunior/Dakly/issues") { open("https://github.com/himadrijunior/Dakly/issues") }
                }
            }

            SectionLabel("Licenses")
            DaklyCard {
                Column {
                    SettingsRow(IconsDakly.key, "Dakly license", "GNU General Public License v3.0") { open("https://www.gnu.org/licenses/gpl-3.0.html") }
                    SettingsRow(
                        IconsDakly.help,
                        "Third-party components",
                        "Kotlin · Jetpack Compose · OkHttp · kotlinx.serialization · Coil · Tink · Inter",
                        trailing = {
                            Text("AGPL-3.0 server / permissive", style = MaterialTheme.typography.labelSmall, color = x.textTertiary, modifier = Modifier.padding(end = 16.dp))
                        },
                    ) { }
                }
            }

            SectionLabel("Privacy")
            DaklyCard {
                Row(Modifier.padding(16.dp)) {
                    Icon(IconsDakly.security, contentDescription = null, tint = x.accentSolid, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Zero analytics. Zero trackers. Your mail stays on your device and your server — Dakly talks to no one else. Credentials are encrypted with the Android Keystore.",
                        style = MaterialTheme.typography.bodySmall,
                        color = x.textSecondary,
                    )
                }
            }

            TextButtonDakly("Copy version info") {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Dakly version", "Dakly for Mailflare $version, GPL-3.0, package ${BuildConfig.APPLICATION_ID}"))
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}
