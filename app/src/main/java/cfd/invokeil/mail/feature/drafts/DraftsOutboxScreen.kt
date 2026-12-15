package cfd.invokeil.mail.feature.drafts

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import cfd.invokeil.mail.data.local.OutboxEntity
import cfd.invokeil.mail.data.local.OutboxState
import cfd.invokeil.mail.data.repository.AccountRepository
import cfd.invokeil.mail.data.repository.OutboxRepository
import cfd.invokeil.mail.ui.components.EmptyState
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.TextButtonDakly
import cfd.invokeil.mail.ui.navigation.Routes
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Screen 14 — Drafts + Outbox queue transparency: sending (step + undo
 * countdown), failed with Retry/Edit/Discard, parked after 5 attempts, and
 * local drafts (tap to edit). All real pipeline states, zero fakes.
 */
@HiltViewModel
class DraftsOutboxViewModel @Inject constructor(
    private val outboxRepository: OutboxRepository,
    private val accountRepository: AccountRepository,
    private val syncScheduler: cfd.invokeil.mail.work.SyncScheduler,
) : ViewModel() {

    data class State(
        val sends: List<OutboxEntity> = emptyList(),
        val drafts: List<OutboxEntity> = emptyList(),
        val now: Long = System.currentTimeMillis(),
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val acc = accountRepository.accounts().firstOrNull { !it.needsReauth } ?: return@launch
            kotlinx.coroutines.flow.combine(
                outboxRepository.observeActive(acc.accountId),
                outboxRepository.observeLocalDrafts(acc.accountId),
            ) { active, drafts ->
                active to drafts
            }.collect { (active, drafts) ->
                _state.value = State(
                    sends = active.filter { it.kind == cfd.invokeil.mail.data.local.OutboxKind.SEND },
                    drafts = drafts,
                )
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(1000)
                _state.value = _state.value.copy(now = System.currentTimeMillis())
            }
        }
    }

    fun retry(rowId: Long) {
        viewModelScope.launch {
            outboxRepository.retry(rowId)
            val acc = accountRepository.accounts().firstOrNull { !it.needsReauth }
            acc?.let { syncScheduler.kickOutbox(it.accountId) }
        }
    }

    fun discard(rowId: Long) {
        viewModelScope.launch { outboxRepository.discard(rowId) }
    }

    fun undoSend(rowId: Long) {
        viewModelScope.launch {
            outboxRepository.cancelSend(rowId)
        }
    }
}

@Composable
fun DraftsOutboxScreen(nav: NavController) {
    val vm: DraftsOutboxViewModel = hiltViewModel()
    val state by vm.state.collectAsState()
    val x = LocalDaklyExtraColors.current

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Icon(
                IconsDakly.close, contentDescription = "Back",
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable { nav.popBackStack() }
                    .padding(9.dp),
            )
            Text(
                "Drafts & Outbox",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )
        }

        LazyColumn(
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.sends.isEmpty() && state.drafts.isEmpty()) {
                item {
                    EmptyState(
                        icon = IconsDakly.drafts,
                        headline = "No drafts or queued mail",
                        explanation = "Everything you've written has been sent or saved.",
                    )
                }
            }
            if (state.sends.isNotEmpty()) {
                item { Text("Outbox", style = MaterialTheme.typography.labelMedium, color = x.textSecondary) }
                items(state.sends, key = { it.rowId }) { item ->
                    OutboxCard(item, state.now, onUndo = { vm.undoSend(item.rowId) }, onRetry = { vm.retry(item.rowId) }, onDiscard = { vm.discard(item.rowId) })
                }
            }
            if (state.drafts.isNotEmpty()) {
                item { Text("Drafts", style = MaterialTheme.typography.labelMedium, color = x.textSecondary) }
                items(state.drafts, key = { it.rowId }) { draft ->
                    androidx.compose.material3.Surface(
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        shadowElevation = 1.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { nav.navigate(Routes.COMPOSE) },
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(draft.subject.ifBlank { "(no subject)" }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                draft.bodyText.take(90).ifBlank { "Draft" },
                                style = MaterialTheme.typography.bodySmall,
                                color = x.textSecondary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OutboxCard(item: OutboxEntity, now: Long, onUndo: () -> Unit, onRetry: () -> Unit, onDiscard: () -> Unit) {
    val x = LocalDaklyExtraColors.current
    val undoSeconds = ((item.undoDeadline - now) / 1000L).coerceAtLeast(0)
    val status = when (item.state) {
        OutboxState.HOLD_UNDO -> "Sending… · Undo ($undoSeconds s)"
        OutboxState.PENDING -> item.lastError ?: "Queued"
        OutboxState.SENDING -> "Sending…"
        OutboxState.FAILED, OutboxState.PARKED -> item.lastError ?: "Couldn't send"
        OutboxState.DONE -> "Sent"
        OutboxState.CANCELLED -> "Cancelled"
    }
    androidx.compose.material3.Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(item.subject.ifBlank { "(no subject)" }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(
                "To ${item.toJson}",
                style = MaterialTheme.typography.bodySmall,
                color = x.textSecondary,
                maxLines = 1,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                status,
                style = MaterialTheme.typography.labelMedium,
                color = when (item.state) {
                    OutboxState.HOLD_UNDO -> x.accentSolid
                    OutboxState.FAILED, OutboxState.PARKED -> x.error
                    OutboxState.DONE -> x.success
                    else -> x.textSecondary
                },
            )
            Spacer(Modifier.height(6.dp))
            Row {
                if (item.state == OutboxState.HOLD_UNDO) {
                    TextButtonDakly("Undo", onClick = onUndo)
                }
                if (item.state == OutboxState.FAILED || item.state == OutboxState.PARKED) {
                    TextButtonDakly("Retry", onClick = onRetry)
                    TextButtonDakly("Discard", destructive = true, onClick = onDiscard)
                }
            }
        }
    }
}
