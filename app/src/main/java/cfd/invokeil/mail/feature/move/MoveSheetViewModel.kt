package cfd.invokeil.mail.feature.move

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cfd.invokeil.mail.data.local.MailboxEntity
import cfd.invokeil.mail.data.repository.EmailRepository
import cfd.invokeil.mail.data.repository.MailboxData
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MoveSheetViewModel @Inject constructor(
    private val mailboxData: MailboxData,
    private val emailRepository: EmailRepository,
) : ViewModel() {

    data class State(
        val folders: List<MailboxEntity> = emptyList(),
        val creating: Boolean = false,
        val newName: String = "",
        val error: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun load(accountId: String) {
        viewModelScope.launch {
            val (roles, custom) = mailboxData.mailboxesFor(accountId)
            _state.value = _state.value.copy(folders = (roles.filter { it.role != null && it.role != "inbox" } + custom))
        }
    }

    fun setNewName(name: String) {
        _state.value = _state.value.copy(newName = name, error = null)
    }

    fun toggleCreating(open: Boolean) {
        _state.value = _state.value.copy(creating = open, error = null)
    }

    fun createFolder(accountId: String, onCreated: () -> Unit) {
        val name = _state.value.newName.trim()
        if (name.isBlank()) return
        viewModelScope.launch {
            try {
                emailRepository.createFolder(accountId, name)
                load(accountId)
                _state.value = _state.value.copy(newName = "", creating = false, error = null)
                onCreated()
            } catch (t: Throwable) {
                _state.value = _state.value.copy(error = t.message ?: "Couldn't create the folder.")
            }
        }
    }

    fun move(accountId: String, emailIds: List<String>, targetMailboxId: String, onDone: () -> Unit) {
        viewModelScope.launch {
            emailRepository.batchMove(accountId, emailIds, targetMailboxId)
            onDone()
        }
    }
}
