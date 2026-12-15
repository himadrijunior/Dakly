package cfd.invokeil.mail.feature.move

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import cfd.invokeil.mail.ui.components.DaklyTextField
import cfd.invokeil.mail.ui.components.TextButtonDakly
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors

/**
 * Screen 15 — Move to folder bottom sheet: role + custom folders with counts,
 * inline "New folder" with duplicate-name validation. Offline = queues.
 */
@Composable
fun MoveSheet(
    accountId: String,
    emailIds: List<String>,
    onDone: () -> Unit,
    onDismiss: () -> Unit,
) {
    val vm: MoveSheetViewModel = hiltViewModel()
    val state by vm.state.collectAsState()
    val x = LocalDaklyExtraColors.current

    LaunchedEffect(accountId) { vm.load(accountId) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.32f))
            .clickable { onDismiss() },
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(MaterialTheme.colorScheme.surface)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp),
        ) {
            Box(
                Modifier
                    .padding(top = 8.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .align(Alignment.CenterHorizontally)
                    .clip(RoundedCornerShape(50))
                    .background(x.divider),
            )
            Text(
                "Move to folder",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            )
            state.folders.forEach { mb ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            vm.move(accountId, emailIds, mb.id, onDone = onDone)
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                ) {
                    Text(
                        mb.name.ifBlank { mb.role ?: "" },
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Text("${mb.unreadEmails}", style = MaterialTheme.typography.labelMedium, color = x.textSecondary)
                }
            }
            Spacer(Modifier.height(10.dp))
            if (!state.creating) {
                TextButtonDakly("New folder", modifier = Modifier.padding(horizontal = 24.dp), onClick = { vm.toggleCreating(true) })
            } else {
                DaklyTextField(
                    label = "Folder name",
                    value = state.newName,
                    onValueChange = { vm.setNewName(it) },
                    error = state.error,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                Row(Modifier.padding(horizontal = 20.dp).padding(top = 10.dp)) {
                    TextButtonDakly("Create") { vm.createFolder(accountId) { vm.toggleCreating(false) } }
                    Spacer(Modifier.width(16.dp))
                    TextButtonDakly("Cancel") { vm.toggleCreating(false) }
                }
            }
        }
    }
}
