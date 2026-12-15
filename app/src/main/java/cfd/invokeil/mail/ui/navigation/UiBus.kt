package cfd.invokeil.mail.ui.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Tiny UI event bus for cross-screen sheets (move-to-folder from list,
 * detail, or multi-select) without nav-arg gymnastics.
 */
object UiBus {
    data class MoveRequest(val accountId: String, val emailIds: List<String>)

    private val _moveRequest = MutableStateFlow<MoveRequest?>(null)
    val moveRequest: StateFlow<MoveRequest?> = _moveRequest

    fun requestMove(accountId: String, emailIds: List<String>) {
        _moveRequest.value = MoveRequest(accountId, emailIds)
    }

    fun consumeMove() {
        _moveRequest.value = null
    }
}
