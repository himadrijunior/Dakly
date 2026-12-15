package cfd.invokeil.mail.feature.compose

import android.net.Uri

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.DaklyTextField
import cfd.invokeil.mail.ui.components.GradientPrimaryButton
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import java.time.Instant

/** Screen 10 — Compose: identity, chips, autosave, attach, send+undo. */
@Composable
fun ComposeScreen(
    nav: NavController,
    replyToEmailId: String?,
    mode: String,
) {
    val vm: ComposeViewModel = hiltViewModel()
    val state by vm.state.collectAsState()
    val x = LocalDaklyExtraColors.current

    LaunchedEffect(replyToEmailId, mode) { vm.init(replyToEmailId, mode) }

    val pickFile = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let {
            val name = it.lastPathSegment ?: "attachment"
            vm.attach(it, name)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding(),
    ) {
        // top bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Icon(
                IconsDakly.close, contentDescription = "Close",
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable {
                        vm.discardOrKeep()
                        nav.popBackStack()
                    }
                    .padding(9.dp),
            )
            Text(
                "Compose",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
            // From identity
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(x.surfaceSunken)
                    .clickable { vm.cycleIdentity() }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(state.fromEmail.ifBlank { "From" }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
                Icon(IconsDakly.chevron, contentDescription = "Switch identity", tint = x.textSecondary, modifier = Modifier.size(16.dp))
            }
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            DaklyTextField(
                label = "To",
                value = state.to,
                onValueChange = { vm.update { s -> s.copy(to = it) } },
                placeholder = "recipient@example.com",
            )
            Spacer(Modifier.height(8.dp))
            if (state.showCc) {
                DaklyTextField("Cc", state.cc, { vm.update { s -> s.copy(cc = it) } })
                Spacer(Modifier.height(8.dp))
                DaklyTextField("Bcc", state.bcc, { vm.update { s -> s.copy(bcc = it) } })
                Spacer(Modifier.height(8.dp))
            } else {
                Text(
                    "Cc/Bcc",
                    style = MaterialTheme.typography.labelMedium,
                    color = x.accentSolid,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { vm.update { s -> s.copy(showCc = true) } }
                        .padding(vertical = 4.dp),
                )
                Spacer(Modifier.height(8.dp))
            }
            DaklyTextField("Subject", state.subject, { vm.update { s -> s.copy(subject = it) } })
            Spacer(Modifier.height(12.dp))
            androidx.compose.material3.OutlinedTextField(
                value = state.body,
                onValueChange = { vm.update { s -> s.copy(body = it) } },
                placeholder = { Text("Write your message…", color = x.textTertiary) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
                shape = RoundedCornerShape(16.dp),
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    unfocusedContainerColor = x.surfaceSunken,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                    focusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                ),
            )
            Spacer(Modifier.height(10.dp))
            // attachments row
            state.attachments.forEach { a ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                        .background(x.surfaceSunken)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(IconsDakly.attach, contentDescription = null, tint = x.textSecondary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${a.name} · ${a.size / 1024} KB",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(IconsDakly.close, contentDescription = "Remove", tint = x.textSecondary,
                        modifier = Modifier.size(24.dp).clickable { vm.removeAttachment(a) }.padding(4.dp))
                }
                Spacer(Modifier.height(6.dp))
            }
            Text(
                if (state.savedAt != null) "Saved · ${state.savedAt}" else "",
                style = MaterialTheme.typography.labelSmall,
                color = x.textTertiary,
            )
            if (state.error != null) {
                Spacer(Modifier.height(6.dp))
                Text(state.error ?: "", style = MaterialTheme.typography.bodySmall, color = x.error)
            }
            Spacer(Modifier.height(16.dp))
        }

        // bottom bar: attach + send
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Icon(
                IconsDakly.attach, contentDescription = "Attach",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable { pickFile.launch("*/*") }
                    .padding(10.dp),
            )
            Text(
                "Attach",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.weight(1f))
            GradientPrimaryButton(
                text = "Send",
                onClick = {
                    vm.send()
                    nav.popBackStack()
                },
                enabled = state.to.isNotBlank(),
                loading = state.sending,
                modifier = Modifier.width(120.dp),
            )
        }
    }
}
