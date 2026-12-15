package cfd.invokeil.mail.feature.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import cfd.invokeil.mail.core.common.TimeFormat
import cfd.invokeil.mail.core.datastore.GeneralSettingsRepository
import cfd.invokeil.mail.data.local.DaklyDatabase
import cfd.invokeil.mail.data.repository.AccountRepository
import cfd.invokeil.mail.data.repository.ConnectionTester
import cfd.invokeil.mail.data.repository.SyncRepository
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.DaklySegmented
import cfd.invokeil.mail.ui.components.GradientPrimaryButton
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.SectionLabel
import cfd.invokeil.mail.ui.components.SettingsHeader
import cfd.invokeil.mail.ui.components.SettingsRow
import cfd.invokeil.mail.ui.components.TextButtonDakly
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Screen 19 — Sync & storage: last sync + Sync now, sync interval (15-min
 * floor, honest system note), offline depth (maps to engine depth), storage
 * breakdown, and the in-app Connection test (real diagnostic, copyable).
 */
@HiltViewModel
class SyncStorageViewModel @Inject constructor(
    val accountRepository: AccountRepository,
    private val syncRepository: SyncRepository,
    private val generalSettings: GeneralSettingsRepository,
    private val connectionTester: ConnectionTester,
    private val db: DaklyDatabase,
) : ViewModel() {

    data class Ui(
        val serverUrl: String = "",
        val depthDays: Int = 30,
        val lastSync: String = "Never",
        val syncing: Boolean = false,
        val messageCount: Int = 0,
        val attachmentBytes: Long = 0,
        val dbBytes: Long = 0,
        val intervalMinutes: Int = 15,
        val test: ConnectionTester.Report? = null,
        val testing: Boolean = false,
        val freedNotice: String? = null,
    )

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    private var accountId: String = ""

    init {
        viewModelScope.launch {
            val acc = accountRepository.accounts().firstOrNull { !it.needsReauth }
            acc?.let {
                accountId = it.accountId
                _ui.value = _ui.value.copy(serverUrl = it.serverUrl, depthDays = it.offlineDepthDays)
                reloadStats(it.accountId, it.lastSyncAt)
            }
            generalSettings.settings.collect { s ->
                _ui.value = _ui.value.copy(intervalMinutes = s.syncIntervalMinutes)
            }
        }
    }

    private suspend fun reloadStats(id: String, lastSyncAt: Long) {
        val messages = db.emailDao().countForAccount(id)
        _ui.value = _ui.value.copy(
            messageCount = messages,
            lastSync = if (lastSyncAt == 0L) "Never" else TimeFormat.rowTime(lastSyncAt),
        )
    }

    fun setInterval(minutes: Int) {
        viewModelScope.launch {
            generalSettings.update { it.copy(syncIntervalMinutes = minutes) }
        }
    }

    fun setDepth(days: Int) {
        if (accountId.isBlank()) return
        viewModelScope.launch {
            accountRepository.setDepth(accountId, days)
            _ui.value = _ui.value.copy(depthDays = days)
        }
    }

    fun syncNow() {
        if (accountId.isBlank()) return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(syncing = true)
            syncRepository.syncNow(accountId)
            val acc = accountRepository.account(accountId)
            reloadStats(accountId, acc?.lastSyncAt ?: 0)
            _ui.value = _ui.value.copy(syncing = false)
        }
    }

    fun runTest() {
        if (accountId.isBlank()) return
        viewModelScope.launch {
            _ui.value = _ui.value.copy(testing = true, test = null)
            val report = connectionTester.run(accountId)
            _ui.value = _ui.value.copy(test = report, testing = false)
        }
    }

    fun reportText(report: ConnectionTester.Report): String = connectionTester.reportText(report)

    /** Prune cached bodies beyond the offline depth — never drafts or outbox. */
    fun freeSpace(context: Context) {
        if (accountId.isBlank()) return
        viewModelScope.launch {
            val depth = _ui.value.depthDays
            if (depth > 0) {
                val cutoff = System.currentTimeMillis() - depth * 86_400_000L
                db.emailDao().pruneBodiesOlderThan(accountId, cutoff)
            }
            val dir = java.io.File(context.cacheDir, "attachments")
            var bytes = 0L
            dir.walkTopDown().filter { it.isFile }.forEach { bytes += it.length() }
            dir.deleteRecursively()
            _ui.value = _ui.value.copy(
                attachmentBytes = 0,
                freedNotice = "Freed ${formatBytes(bytes)} of attachment cache. Mail stays on your server.",
            )
        }
    }

    fun measure(context: Context) {
        val dir = java.io.File(context.cacheDir, "attachments")
        var bytes = 0L
        dir.walkTopDown().filter { it.isFile }.forEach { bytes += it.length() }
        _ui.value = _ui.value.copy(
            attachmentBytes = bytes,
            dbBytes = context.getDatabasePath("dakly.db").length(),
        )
    }

    private fun formatBytes(b: Long): String = when {
        b >= 1 shl 30 -> "%.1f GB".format(b / 1e9)
        b >= 1 shl 20 -> "%.1f MB".format(b / 1e6)
        b >= 1 shl 10 -> "%.1f KB".format(b / 1e3)
        else -> "$b B"
    }
}

@Composable
fun SyncStorageScreen(nav: NavController) {
    val vm: SyncStorageViewModel = hiltViewModel()
    val ui by vm.ui.collectAsState()
    val x = LocalDaklyExtraColors.current
    val context = LocalContext.current
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.measure(context) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        SettingsHeader("Sync and storage", onBack = { nav.popBackStack() }, subtitle = ui.serverUrl.removePrefix("https://"))

        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            // Last sync + Sync now
            DaklyCard {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            if (ui.syncing) IconsDakly.sync else IconsDakly.cloudDone,
                            contentDescription = null,
                            tint = x.accentSolid,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (ui.syncing) "Syncing…" else "Synced",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text("Last sync: ${ui.lastSync}", style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    GradientPrimaryButton("Sync now", onClick = { vm.syncNow() }, loading = ui.syncing)
                }
            }

            // Background sync interval
            DaklyCard {
                Column(Modifier.padding(16.dp)) {
                    Text("Background sync interval", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Android enforces a minimum of 15 minutes for background work. While the app is open, sync is instant.",
                        style = MaterialTheme.typography.bodySmall,
                        color = x.textSecondary,
                    )
                    Spacer(Modifier.height(12.dp))
                    DaklySegmented(
                        options = listOf("15 min", "30 min", "1 h", "6 h", "Manual"),
                        selected = when (ui.intervalMinutes) {
                            15 -> 0; 30 -> 1; 60 -> 2; 180 -> 3; 0 -> 4; else -> 0
                        },
                    ) { idx ->
                        vm.setInterval(listOf(15, 30, 60, 180, 0)[idx])
                    }
                }
            }

            // Offline depth
            DaklyCard {
                Column(Modifier.padding(16.dp)) {
                    Text("Offline depth", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "How much mail Dakly keeps encrypted on this device for offline reading and search.",
                        style = MaterialTheme.typography.bodySmall,
                        color = x.textSecondary,
                    )
                    Spacer(Modifier.height(12.dp))
                    DaklySegmented(
                        options = listOf("7 days", "14 days", "30 days", "All"),
                        selected = when (ui.depthDays) {
                            7 -> 0; 14 -> 1; 30 -> 2; -1 -> 3; else -> 2
                        },
                    ) { idx -> vm.setDepth(listOf(7, 14, 30, -1)[idx]) }
                }
            }

            // Storage breakdown
            DaklyCard {
                Column(Modifier.padding(16.dp)) {
                    Text("Local storage", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(10.dp))
                    StorageRow("Messages & headers", "${ui.messageCount} messages")
                    StorageRow("Local database (bodies, FTS index)", formatBytesUi(ui.dbBytes))
                    StorageRow("Cached attachments", formatBytesUi(ui.attachmentBytes))
                    ui.freedNotice?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = x.success)
                    }
                    Spacer(Modifier.height(8.dp))
                    TextButtonDakly("Free up space (clear attachment cache)") { vm.freeSpace(context) }
                }
            }

            // Connection test (owner-requested): real diagnostics, copyable report.
            DaklyCard {
                Column(Modifier.padding(16.dp)) {
                    Text("Connection test", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Runs a real round against your server: reachability, sign-in state, one delta-sync round. Screenshot or copy the result.",
                        style = MaterialTheme.typography.bodySmall,
                        color = x.textSecondary,
                    )
                    Spacer(Modifier.height(12.dp))
                    GradientPrimaryButton("Run connection test", onClick = { vm.runTest() }, loading = ui.testing)
                    ui.test?.let { report ->
                        Spacer(Modifier.height(14.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            report.steps.forEach { step ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(if (step.passed) x.success.copy(alpha = 0.14f) else x.error.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            if (step.passed) "✓" else "!",
                                            color = if (step.passed) x.success else x.error,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(step.title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                                        Text(step.detail, style = MaterialTheme.typography.bodySmall, color = x.textSecondary)
                                    }
                                    Spacer(Modifier.weight(1f))
                                    Text("${step.durationMs} ms", style = MaterialTheme.typography.labelSmall, color = x.textTertiary)
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        TextButtonDakly("Copy report") {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Dakly connection test", vm.reportText(report)))
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun StorageRow(label: String, value: String) {
    val x = LocalDaklyExtraColors.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = x.textSecondary, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

private fun formatBytesUi(b: Long): String = when {
    b >= 1 shl 30 -> "%.1f GB".format(b / 1e9)
    b >= 1 shl 20 -> "%.1f MB".format(b / 1e6)
    b >= 1 shl 10 -> "%.1f KB".format(b / 1e3)
    else -> "$b B"
}
