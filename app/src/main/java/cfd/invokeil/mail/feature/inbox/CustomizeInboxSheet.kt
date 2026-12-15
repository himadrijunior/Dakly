package cfd.invokeil.mail.feature.inbox

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cfd.invokeil.mail.core.datastore.AppearanceRepository
import cfd.invokeil.mail.core.datastore.DaklyDensity
import cfd.invokeil.mail.ui.components.DaklySegmented
import cfd.invokeil.mail.ui.components.DaklySwitch
import cfd.invokeil.mail.ui.components.TextButtonDakly
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Screen 37 — Customize inbox quick sheet: density, category chips, priority
 * section, sender avatars, preview lines — LIVE-apply (no Apply button, owner
 * decision #5), the inbox behind the sheet updates instantly.
 */
@HiltViewModel
class CustomizeSheetViewModel @Inject constructor(
    val appearanceRepository: AppearanceRepository,
) : ViewModel() {
    fun update(transform: (cfd.invokeil.mail.core.datastore.AppearanceSettings) -> cfd.invokeil.mail.core.datastore.AppearanceSettings) {
        viewModelScope.launch { appearanceRepository.update(transform) }
    }
}

@Composable
fun CustomizeInboxSheet(onDone: () -> Unit, onMore: () -> Unit) {
    val vm: CustomizeSheetViewModel = hiltViewModel()
    val settings by vm.appearanceRepository.settings.collectAsState()
    val x = LocalDaklyExtraColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
    ) {
        Text(
            "Customize inbox",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        SheetToggleRow("Category chips & bundles", settings.showCategories) { checked ->
            vm.update { s -> s.copy(showCategories = checked) }
        }
        SheetToggleRow("Priority section", settings.showPriority) { checked ->
            vm.update { s -> s.copy(showPriority = checked) }
        }
        SheetToggleRow("Sender avatars", settings.showAvatars) { checked ->
            vm.update { s -> s.copy(showAvatars = checked) }
        }
        Spacer(Modifier.height(8.dp))
        Text("Density", style = MaterialTheme.typography.labelMedium, color = x.textSecondary)
        Spacer(Modifier.height(6.dp))
        DaklySegmented(
            options = listOf("Comfortable", "Compact"),
            selected = if (settings.density == DaklyDensity.COMFORTABLE) 0 else 1,
        ) { i ->
            vm.update { s -> s.copy(density = if (i == 0) DaklyDensity.COMFORTABLE else DaklyDensity.COMPACT) }
        }
        Spacer(Modifier.height(14.dp))
        Text("Preview lines", style = MaterialTheme.typography.labelMedium, color = x.textSecondary)
        Spacer(Modifier.height(6.dp))
        DaklySegmented(
            options = listOf("1", "2", "None"),
            selected = when (settings.previewLines) { 1 -> 0; 2 -> 1; else -> 2 },
        ) { i ->
            vm.update { s -> s.copy(previewLines = when (i) { 0 -> 1; 1 -> 2; else -> 0 }) }
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButtonDakly("More in Appearance", onClick = onMore)
            Spacer(Modifier.weight(1f))
            TextButtonDakly("Done", onClick = onDone)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun SheetToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 8.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        DaklySwitch(checked = checked, onCheckedChange = onChange)
    }
}
