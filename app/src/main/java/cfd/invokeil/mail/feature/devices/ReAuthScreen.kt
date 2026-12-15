package cfd.invokeil.mail.feature.devices

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import cfd.invokeil.mail.MainActivity
import cfd.invokeil.mail.core.datastore.AppearanceRepository
import cfd.invokeil.mail.data.repository.AccountRepository
import cfd.invokeil.mail.ui.components.AnimatedDaklyLoader
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.DaklyTextField
import cfd.invokeil.mail.ui.components.GradientPrimaryButton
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
 * Screen 22 — Re-auth after device-key death (password/2FA change).
 * Local mail stays readable; queued actions are KEPT and replay after
 * re-auth (flow 8). Also the standalone splash-routing destination.
 */
@HiltViewModel
class ReAuthViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
) : ViewModel() {

    data class State(
        val server: String = "",
        val email: String = "",
        val password: String = "",
        val busy: Boolean = false,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val acc = accountRepository.accounts().firstOrNull { it.needsReauth }
                ?: accountRepository.accounts().firstOrNull()
            _state.value = _state.value.copy(
                server = acc?.serverUrl?.removePrefix("https://") ?: "",
                email = acc?.email ?: "",
            )
        }
    }

    fun update(transform: (State) -> State) { _state.value = transform(_state.value) }

    fun reauth(onSuccess: () -> Unit) {
        viewModelScope.launch {
            val acc = accountRepository.accounts().firstOrNull { it.needsReauth }
                ?: accountRepository.accounts().firstOrNull()
                ?: return@launch
            _state.value = _state.value.copy(busy = true, error = null)
            try {
                when (val r = accountRepository.reauthenticate(acc, _state.value.password, cfd.invokeil.mail.DeviceNames.current())) {
                    is AccountRepository.SignInOutcome.NeedsMfa ->
                        _state.value = _state.value.copy(busy = false, error = "Two-factor is required — use the sign-in flow again.")
                    is AccountRepository.SignInOutcome.Authenticated -> {
                        _state.value = _state.value.copy(busy = false)
                        onSuccess()
                    }
                    is AccountRepository.SignInOutcome.ZeroAccess -> {
                        _state.value = _state.value.copy(busy = false)
                        onSuccess()
                    }
                }
            } catch (t: Throwable) {
                _state.value = _state.value.copy(
                    busy = false,
                    error = cfd.invokeil.mail.core.common.normalize(t).detail,
                )
            }
        }
    }

    fun signOut(wipe: Boolean) {
        viewModelScope.launch {
            val acc = accountRepository.accounts().firstOrNull() ?: return@launch
            accountRepository.signOut(acc, wipe)
        }
    }
}

@Composable
fun ReAuthScreen(nav: NavController, standalone: Boolean) {
    val vm: ReAuthViewModel = hiltViewModel()
    val state by vm.state.collectAsState()
    val x = LocalDaklyExtraColors.current

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(28.dp))
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Icon(
                cfd.invokeil.mail.ui.components.IconsDakly.lock,
                contentDescription = null,
                tint = x.warning,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "Session expired",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Sign in again to resume sync",
            style = MaterialTheme.typography.displayMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Your session expired because your password or two-step verification changed on the server. Your offline mail and queued actions are kept.",
            style = MaterialTheme.typography.bodyMedium,
            color = x.textSecondary,
        )
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Icon(cfd.invokeil.mail.ui.components.IconsDakly.dns, contentDescription = null, tint = x.textSecondary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(state.server, style = MaterialTheme.typography.labelMedium, color = x.textSecondary)
        }
        Spacer(Modifier.height(16.dp))
        DaklyTextField("Email address", state.email, { vm.update { s -> s.copy(email = it) } })
        Spacer(Modifier.height(10.dp))
        DaklyTextField(
            "Password or app-password",
            state.password,
            { vm.update { s -> s.copy(password = it) } },
            password = true,
            error = state.error,
        )
        Spacer(Modifier.height(18.dp))
        GradientPrimaryButton(
            text = "Sign in again",
            loading = state.busy,
        ) {
            vm.reauth {
                nav.navigate(Routes.INBOX) {
                    popUpTo(0) { inclusive = true }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        TextButtonDakly("Browse offline mail", destructive = false) {
            nav.navigate(Routes.INBOX) {
                popUpTo(0) { inclusive = true }
            }
        }
        Spacer(Modifier.height(20.dp))
        TextButtonDakly("Sign out instead", destructive = true) {
            vm.signOut(wipe = false)
            nav.navigate(Routes.WELCOME) { popUpTo(0) { inclusive = true } }
        }
        Spacer(Modifier.height(36.dp))
    }
}
