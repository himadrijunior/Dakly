package cfd.invokeil.mail.feature.onboarding

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import cfd.invokeil.mail.R
import cfd.invokeil.mail.core.common.AppError
import cfd.invokeil.mail.core.common.UrlNormalizer
import cfd.invokeil.mail.core.datastore.AppearanceRepository
import cfd.invokeil.mail.core.network.DaklyUserAgent
import cfd.invokeil.mail.data.repository.AccountRepository
import cfd.invokeil.mail.data.repository.EmailRepository
import cfd.invokeil.mail.data.repository.SyncRepository
import cfd.invokeil.mail.notification.Notifier
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.DaklyTextField
import cfd.invokeil.mail.ui.components.GradientPrimaryButton
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.SecondaryButton
import cfd.invokeil.mail.ui.components.TextButtonDakly
import cfd.invokeil.mail.ui.components.UpcomingState
import cfd.invokeil.mail.ui.navigation.Routes
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Onboarding state shared across screens 02–06 (one VM instance across the
 * onboarding subgraph — the NavHost scopes it explicitly to the Activity so
 * every destination sees the same serverUrl / credentials state).
 */
@HiltViewModel
class OnboardingViewModel @Inject constructor(
    val accountRepository: AccountRepository,
    private val syncRepository: SyncRepository,
    val appearanceRepository: AppearanceRepository,
    private val notifier: Notifier,
) : ViewModel() {

    data class State(
        val serverUrl: String = "",
        val serverChecked: Boolean = false,
        val checking: Boolean = false,
        val serverError: String? = null,
        val isMailflare: Boolean = false,
        val email: String = "",
        val password: String = "",
        val challengeToken: String? = null,
        val busy: Boolean = false,
        val signInError: String? = null,
        val account: cfd.invokeil.mail.data.local.AccountEntity? = null,
        val firstSyncDone: Boolean = false,
        val depthChoice: Int = 30,
        val syncProgress: Int = 0,
        val mailboxesFound: Int = 0,
        val messagesSynced: Int = 0,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    fun update(transform: (State) -> State) {
        _state.value = transform(_state.value)
    }

    /** Screen 03: normalize + probe /.well-known/jmap (unauthenticated is fine — validates it IS a JMAP server). */
    fun checkServer(raw: String) {
        val norm = UrlNormalizer.normalize(raw)
        if (norm.error != null) {
            update { it.copy(serverError = norm.error, serverChecked = false, isMailflare = false) }
            return
        }
        update { it.copy(serverUrl = norm.url, checking = true, serverError = null) }
        viewModelScope.launch {
            // An unauthenticated discovery still proves it's a Mailflare/JMAP host;
            // full session check happens at sign-in with credentials.
            try {
                val session = accountRepository.fetchSessionPreview(norm.url)
                update { it.copy(checking = false, serverChecked = true, isMailflare = true) }
            } catch (t: Throwable) {
                val err = when (val e = cfd.invokeil.mail.core.common.normalize(t)) {
                    is AppError.CloudflareBlocked -> e.detail
                    is AppError.Offline -> "Can't reach the server. Check the address or your connection."
                    is AppError.Unauthorized -> null // 401 on anonymous GET = endpoint exists, auth needed → valid server
                    else -> e.detail
                }
                if (err == null) {
                    update { it.copy(checking = false, serverChecked = true, isMailflare = true) }
                } else {
                    update { it.copy(checking = false, serverChecked = false, serverError = err) }
                }
            }
        }
    }

    /** Screen 04: password sign-in → device key (or MFA challenge). */
    fun signInPassword(onMfa: (String) -> Unit, onSuccess: () -> Unit, onZeroAccess: () -> Unit) {
        update { it.copy(busy = true, signInError = null) }
        viewModelScope.launch {
            try {
                when (val r = accountRepository.signInPassword(
                    _state.value.serverUrl,
                    _state.value.email.trim(),
                    _state.value.password,
                    deviceName(),
                )) {
                    is AccountRepository.SignInOutcome.NeedsMfa -> {
                        update { it.copy(busy = false, challengeToken = r.challengeToken) }
                        onMfa(r.challengeToken)
                    }
                    is AccountRepository.SignInOutcome.Authenticated -> {
                        finishSignIn(r.account, onSuccess)
                    }
                    is AccountRepository.SignInOutcome.ZeroAccess -> {
                        update { it.copy(busy = false, account = r.account) }
                        onZeroAccess()
                    }
                }
            } catch (t: Throwable) {
                update { it.copy(busy = false, signInError = cfd.invokeil.mail.core.common.normalize(t).detail) }
            }
        }
    }

    /** Screen 05: challenge + code completion. */
    fun verifyCode(code: String, onSuccess: () -> Unit, onZeroAccess: () -> Unit) {
        val token = _state.value.challengeToken ?: return
        update { it.copy(busy = true, signInError = null) }
        viewModelScope.launch {
            try {
                when (val r = accountRepository.signInChallenge(
                    _state.value.serverUrl, token, code.trim(), deviceName(),
                    _state.value.email.takeIf { e -> e.isNotBlank() },
                )) {
                    is AccountRepository.SignInOutcome.NeedsMfa ->
                        update { it.copy(busy = false, signInError = "That code didn't work. Try again.") }
                    is AccountRepository.SignInOutcome.Authenticated -> finishSignIn(r.account, onSuccess)
                    is AccountRepository.SignInOutcome.ZeroAccess -> {
                        update { it.copy(busy = false, account = r.account) }
                        onZeroAccess()
                    }
                }
            } catch (t: Throwable) {
                update { it.copy(busy = false, signInError = cfd.invokeil.mail.core.common.normalize(t).detail) }
            }
        }
    }

    /** Advanced: app-password (Basic auth, any username). */
    fun signInAppPassword(username: String, password: String, onSuccess: () -> Unit, onZeroAccess: () -> Unit) {
        update { it.copy(busy = true, signInError = null) }
        viewModelScope.launch {
            try {
                when (val r = accountRepository.signInAppPassword(_state.value.serverUrl, username.trim(), password)) {
                    is AccountRepository.SignInOutcome.Authenticated -> finishSignIn(r.account, onSuccess)
                    is AccountRepository.SignInOutcome.ZeroAccess -> { update { it.copy(busy = false, account = r.account) }; onZeroAccess() }
                    is AccountRepository.SignInOutcome.NeedsMfa -> update { it.copy(busy = false) }
                }
            } catch (t: Throwable) {
                update { it.copy(busy = false, signInError = cfd.invokeil.mail.core.common.normalize(t).detail) }
            }
        }
    }

    /** Advanced: import a jmap-scoped API key. */
    fun signInImportedKey(email: String, key: String, onSuccess: () -> Unit, onZeroAccess: () -> Unit) {
        if (!email.contains("@") || email.isBlank()) {
            update { it.copy(signInError = "Enter the email address this API key belongs to.") }
            return
        }
        if (key.isBlank()) {
            update { it.copy(signInError = "Paste your jmap-scoped API key.") }
            return
        }
        update { it.copy(busy = true, signInError = null) }
        viewModelScope.launch {
            try {
                when (val r = accountRepository.signInImportedKey(_state.value.serverUrl, email.trim(), key.trim())) {
                    is AccountRepository.SignInOutcome.Authenticated -> finishSignIn(r.account, onSuccess)
                    is AccountRepository.SignInOutcome.ZeroAccess -> { update { it.copy(busy = false, account = r.account) }; onZeroAccess() }
                    is AccountRepository.SignInOutcome.NeedsMfa -> update { it.copy(busy = false) }
                }
            } catch (t: Throwable) {
                update { it.copy(busy = false, signInError = cfd.invokeil.mail.core.common.normalize(t).detail) }
            }
        }
    }

    private suspend fun finishSignIn(account: cfd.invokeil.mail.data.local.AccountEntity, onSuccess: () -> Unit) {
        notifier.ensureChannels(account.accountId)
        update { it.copy(busy = false, account = account) }
        onSuccess()
    }

    /** Screen 06: first window sync with real progress + depth choice. */
    fun firstSync(onDone: () -> Unit) {
        val account = _state.value.account ?: return
        viewModelScope.launch {
            update { it.copy(depthChoice = _state.value.depthChoice) }
            accountRepository.setDepth(account.accountId, _state.value.depthChoice)
            val result = syncRepository.syncNow(account.accountId, deep = true)
            result.onSuccess {
                val count = syncRepository.countMessages(account.accountId)
                val mailboxes = syncRepository.countMailboxes(account.accountId)
                update { s -> s.copy(firstSyncDone = true, messagesSynced = count, mailboxesFound = mailboxes, syncProgress = 100) }
            }
            // Non-blocking: user can enter the inbox as soon as the window lands.
            onDone()
        }
    }

    fun chooseDepth(days: Int) {
        update { it.copy(depthChoice = days) }
    }

    fun deviceName(): String = "${Build.MANUFACTURER} ${Build.MODEL}"
}
