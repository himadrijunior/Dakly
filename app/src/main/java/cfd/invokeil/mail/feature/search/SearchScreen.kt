package cfd.invokeil.mail.feature.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import cfd.invokeil.mail.data.local.EmailEntity
import cfd.invokeil.mail.data.repository.AccountRepository
import cfd.invokeil.mail.data.repository.SearchRepository
import cfd.invokeil.mail.data.repository.SmartActions
import cfd.invokeil.mail.domain.SearchFilter
import cfd.invokeil.mail.domain.SearchQueryParser
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.DaklyTextField
import cfd.invokeil.mail.ui.components.EmailRow
import cfd.invokeil.mail.ui.components.EmptyState
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.SmartPill
import cfd.invokeil.mail.ui.components.TextButtonDakly
import cfd.invokeil.mail.ui.navigation.Routes
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Search (11): recent searches, filter chips, syntax hint — local-first then
 * server. Results (12): same rows as inbox, smart pills included.
 */
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val searchRepository: SearchRepository,
    private val accountRepository: AccountRepository,
) : ViewModel() {

    data class State(
        val query: String = "",
        val filter: SearchFilter = SearchFilter(),
        val results: List<EmailEntity> = emptyList(),
        val searching: Boolean = false,
        val searchedServer: Boolean = false,
        val serverError: String? = null,
        val offline: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun updateQuery(q: String) {
        _state.value = _state.value.copy(query = q, filter = SearchQueryParser.parse(q))
    }

    fun submit() {
        val filter = _state.value.filter
        _state.value = _state.value.copy(searching = true)
        viewModelScope.launch {
            val acc = accountRepository.accounts().firstOrNull { !it.needsReauth }?.accountId ?: return@launch
            val local = searchRepository.searchLocal(acc, filter)
            _state.value = _state.value.copy(results = local, searching = false)
        }
    }

    fun searchServer() {
        val filter = _state.value.filter
        _state.value = _state.value.copy(searching = true, serverError = null)
        viewModelScope.launch {
            val account = accountRepository.accounts().firstOrNull { !it.needsReauth } ?: return@launch
            val r = searchRepository.searchServer(account.accountId, filter)
            r.onSuccess { serverRows ->
                val local = searchRepository.searchLocal(account.accountId, filter)
                val merged = searchRepository.merge(local, serverRows)
                _state.value = _state.value.copy(results = merged, searching = false, searchedServer = true)
            }.onFailure { e ->
                _state.value = _state.value.copy(searching = false, serverError = e.message)
            }
        }
    }
}

/** Screen 11 — Search entry. */
@Composable
fun SearchScreen(nav: NavController) {
    val vm: SearchViewModel = hiltViewModel()
    val state by vm.state.collectAsState()
    val x = LocalDaklyExtraColors.current
    val focus = androidx.compose.runtime.remember { FocusRequester() }

    LaunchedEffect(Unit) { focus.requestFocus() }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                IconsDakly.close, contentDescription = "Back",
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable { nav.popBackStack() }
                    .padding(9.dp),
            )
            Spacer(Modifier.width(8.dp))
            DaklyTextField(
                label = "",
                value = state.query,
                onValueChange = { vm.updateQuery(it) },
                placeholder = "Search in mail",
                leadingIcon = IconsDakly.search,
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
            TextButtonDakly("Go", onClick = { vm.submit() })
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "Try:  from:anna  is:unread  has:attachment  after:2026-01-01  \"exact phrase\"  -exclude",
            style = MaterialTheme.typography.bodySmall,
            color = x.textSecondary,
        )
        Spacer(Modifier.height(20.dp))
        // filter chips: From / To / Has attachment / Unread / Date
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChipDakly("Unread", state.filter.unreadOnly) { vm.updateQuery(state.query + " is:unread") }
            FilterChipDakly("Has attachment", state.filter.hasAttachment) { vm.updateQuery(state.query + " has:attachment") }
            FilterChipDakly("Flagged", state.filter.flaggedOnly) { vm.updateQuery(state.query + " is:flagged") }
        }
        Spacer(Modifier.height(24.dp))
        if (state.results.isEmpty() && !state.searching) {
            EmptyState(
                icon = IconsDakly.search,
                headline = "Search your mail",
                explanation = "Results come instantly from your offline cache, then optionally from the server.",
            )
        }
        if (state.searching) {
            androidx.compose.material3.CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
        }
        // results list (screen 12 behavior inline)
        state.results.forEach { email ->
            Column {
                EmailRow(
                    email = email,
                    onClick = { nav.navigate(Routes.messageDetail(email.id)) },
                    onLongPress = { },
                )
                HorizontalHairline()
            }
        }
        if (state.results.isNotEmpty() && !state.searchedServer) {
            Spacer(Modifier.height(12.dp))
            TextButtonDakly("Search on server too", onClick = { vm.searchServer() })
        }
        if (state.serverError != null) {
            Spacer(Modifier.height(8.dp))
            Text(state.serverError ?: "", style = MaterialTheme.typography.bodySmall, color = x.error)
        }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
fun FilterChipDakly(label: String, selected: Boolean, onClick: () -> Unit) {
    val x = LocalDaklyExtraColors.current
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        color = if (selected) androidx.compose.ui.graphics.Color.White else x.textSecondary,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) x.accentSolid else x.surfaceSunken)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
private fun HorizontalHairline() {
    val x = LocalDaklyExtraColors.current
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .padding(start = 72.dp)
            .background(x.divider),
    )
}
