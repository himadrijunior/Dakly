package cfd.invokeil.mail.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import cfd.invokeil.mail.core.common.normalize
import cfd.invokeil.mail.core.security.SecretStore
import cfd.invokeil.mail.data.remote.mcp.McpClient
import cfd.invokeil.mail.data.repository.AccountRepository
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.DaklyTextField
import cfd.invokeil.mail.ui.components.GradientPrimaryButton
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.SecondaryButton
import cfd.invokeil.mail.ui.components.SectionLabel
import cfd.invokeil.mail.ui.components.SettingsHeader
import cfd.invokeil.mail.ui.components.TextButtonDakly
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val ADMIN_STORE_KEY = "admin_global"
private const val ALIAS_MCP_URL = "mcp_url"
private const val ALIAS_MCP_KEY = "mcp_key"

@HiltViewModel
class AdminViewModel @Inject constructor(
    private val secretStore: SecretStore,
    private val accountRepository: AccountRepository,
    private val mcpClient: McpClient,
) : ViewModel() {

    data class UiState(
        val mcpUrl: String = "",
        val apiKeyInput: String = "",
        val hasSavedKey: Boolean = false,
        val loading: Boolean = false,
        val connectedServer: String? = null,
        val tools: List<McpClient.McpTool> = emptyList(),
        val selectedToolOutput: String? = null,
        val selectedToolName: String? = null,
        val error: String? = null,
    )

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()
    private var sessionId: String? = null

    init {
        viewModelScope.launch {
            val savedUrl = secretStore.get(ADMIN_STORE_KEY, ALIAS_MCP_URL)
            val savedKey = secretStore.get(ADMIN_STORE_KEY, ALIAS_MCP_KEY)
            val defaultUrl = savedUrl ?: accountRepository.accounts().firstOrNull()?.serverUrl
                ?.trimEnd('/')?.plus("/mcp").orEmpty()
            _ui.update {
                it.copy(
                    mcpUrl = defaultUrl,
                    hasSavedKey = !savedKey.isNullOrBlank(),
                )
            }
            if (!savedKey.isNullOrBlank() && defaultUrl.isNotBlank()) {
                connect(defaultUrl, savedKey, persist = false)
            }
        }
    }

    fun updateUrl(url: String) = _ui.update { it.copy(mcpUrl = url, error = null) }
    fun updateKey(key: String) = _ui.update { it.copy(apiKeyInput = key, error = null) }

    fun connectWithInput() {
        val state = _ui.value
        val keyToUse = state.apiKeyInput.trim().ifBlank {
            secretStore.get(ADMIN_STORE_KEY, ALIAS_MCP_KEY).orEmpty()
        }
        connect(state.mcpUrl.trim(), keyToUse, persist = true)
    }

    private fun connect(url: String, key: String, persist: Boolean) {
        if (url.isBlank() || key.isBlank()) {
            _ui.update { it.copy(error = "Enter both the MCP server URL (e.g. https://mail.example.com/mcp) and your Admin key.") }
            return
        }
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null) }
            runCatching { mcpClient.connectAndListTools(url, key) }
                .onSuccess { session ->
                    sessionId = session.sessionId
                    if (persist) {
                        secretStore.put(ADMIN_STORE_KEY, ALIAS_MCP_URL, url)
                        secretStore.put(ADMIN_STORE_KEY, ALIAS_MCP_KEY, key)
                    }
                    _ui.update {
                        it.copy(
                            loading = false,
                            hasSavedKey = true,
                            apiKeyInput = "",
                            connectedServer = buildString {
                                append(session.serverName)
                                if (session.serverVersion.isNotBlank()) append(" v${session.serverVersion}")
                            },
                            tools = session.tools,
                        )
                    }
                }
                .onFailure { err ->
                    _ui.update {
                        it.copy(
                            loading = false,
                            error = normalize(err).message ?: "Could not connect to MCP server.",
                        )
                    }
                }
        }
    }

    fun runTool(toolName: String) {
        val key = secretStore.get(ADMIN_STORE_KEY, ALIAS_MCP_KEY) ?: return
        val url = _ui.value.mcpUrl.trim()
        viewModelScope.launch {
            _ui.update { it.copy(loading = true, error = null, selectedToolName = toolName) }
            runCatching { mcpClient.callTool(url, key, sessionId, toolName) }
                .onSuccess { out ->
                    _ui.update { it.copy(loading = false, selectedToolOutput = out) }
                }
                .onFailure { err ->
                    _ui.update { it.copy(loading = false, error = normalize(err).message ?: "Tool call failed.") }
                }
        }
    }

    fun disconnect() {
        secretStore.removeAll(ADMIN_STORE_KEY)
        sessionId = null
        _ui.update {
            it.copy(
                hasSavedKey = false,
                apiKeyInput = "",
                connectedServer = null,
                tools = emptyList(),
                selectedToolOutput = null,
                selectedToolName = null,
                error = null,
            )
        }
    }
}

/**
 * Screen 32 — Admin & MCP console. Normal users do not need an Admin key
 * for Mail/Calendar/Contacts; server admins can optionally connect their
 * Mailflare Admin MCP key (`/mcp`, Streamable HTTP) stored in SecretStore.
 */
@Composable
fun AdminScreen(nav: NavController, vm: AdminViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsState()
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
            title = "Admin & MCP",
            onBack = { nav.popBackStack() },
            subtitle = if (ui.connectedServer != null) "Connected · ${ui.connectedServer}" else "Optional · for Mailflare server admins",
        )

        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            DaklyCard {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                    Icon(
                        IconsDakly.info,
                        contentDescription = null,
                        tint = x.accentSolid,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        "Normal users don't need an Admin key to read or send mail. " +
                            "Only connect a key from Mailflare Admin → API keys if you manage domains, accounts, or mailboxes. Admin keys cannot read or send mail.",
                        style = MaterialTheme.typography.bodySmall,
                        color = x.textSecondary,
                    )
                }
            }

            SectionLabel("MCP Connection (Streamable HTTP)")
            DaklyCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    DaklyTextField(
                        label = "Server MCP URL",
                        value = ui.mcpUrl,
                        onValueChange = vm::updateUrl,
                        placeholder = "https://mail.example.com/mcp",
                    )
                    DaklyTextField(
                        label = if (ui.hasSavedKey) "Replace Admin MCP Key (saved securely)" else "Admin MCP Bearer Key",
                        value = ui.apiKeyInput,
                        onValueChange = vm::updateKey,
                        placeholder = if (ui.hasSavedKey) "••••••••••••••••" else "ep_...",
                        password = true,
                    )
                    ui.error?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = x.error)
                    }
                    GradientPrimaryButton(
                        text = if (ui.hasSavedKey && ui.apiKeyInput.isBlank()) "Refresh MCP Tools" else "Connect Admin MCP",
                        loading = ui.loading,
                        onClick = vm::connectWithInput,
                    )
                    if (ui.hasSavedKey) {
                        SecondaryButton(
                            text = "Disconnect Admin Key",
                            enabled = !ui.loading,
                            onClick = vm::disconnect,
                        )
                    }
                }
            }

            AnimatedVisibility(visible = ui.tools.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionLabel("Exposed Admin Tools (${ui.tools.size})")
                    DaklyCard {
                        Column {
                            ui.tools.forEachIndexed { idx, tool ->
                                if (idx > 0) HorizontalDivider(color = x.divider)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(enabled = !ui.loading) { vm.runTool(tool.name) }
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            tool.name,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        if (tool.description.isNotBlank()) {
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                tool.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = x.textSecondary,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    TextButtonDakly("Run") { vm.runTool(tool.name) }
                                }
                            }
                        }
                    }
                }
            }

            ui.selectedToolOutput?.let { out ->
                SectionLabel("Response · ${ui.selectedToolName ?: "Tool"}")
                DaklyCard {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(x.surfaceSunken)
                            .padding(12.dp),
                    ) {
                        Text(
                            out,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}
