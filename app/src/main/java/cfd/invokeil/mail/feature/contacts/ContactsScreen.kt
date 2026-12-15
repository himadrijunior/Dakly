package cfd.invokeil.mail.feature.contacts

import android.content.Intent
import android.net.Uri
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import cfd.invokeil.mail.data.remote.rest.CardDavClient
import cfd.invokeil.mail.data.repository.AccountRepository
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.DaklyTextField
import cfd.invokeil.mail.ui.components.ErrorCard
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.InboxSkeleton
import cfd.invokeil.mail.ui.components.InitialAvatar
import cfd.invokeil.mail.ui.components.NotEnabledState
import cfd.invokeil.mail.ui.components.SettingsHeader
import cfd.invokeil.mail.ui.components.TextButtonDakly
import cfd.invokeil.mail.ui.components.UpcomingState
import cfd.invokeil.mail.ui.navigation.Routes
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** In-memory contact cache so the detail screen can look contacts up by uid. */
@Singleton
class ContactsCache @Inject constructor() {
    private val contacts = mutableListOf<CardDavClient.VCardContact>()

    @Synchronized
    fun replace(list: List<CardDavClient.VCardContact>) {
        contacts.clear()
        contacts.addAll(list)
    }

    @Synchronized
    fun byUid(uid: String): CardDavClient.VCardContact? = contacts.firstOrNull { it.uid == uid }
}

/**
 * Screen 27 — Contacts. REAL CardDAV (admin-gated on Mailflare): honest
 * states — Ready / Not enabled / Error. Adding contacts needs CardDAV PUT
 * and ships later; nothing is faked.
 */
@HiltViewModel
class ContactsViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val cardDavClient: CardDavClient,
    private val cache: ContactsCache,
) : ViewModel() {

    sealed class Ui {
        data object Loading : Ui()
        data class Ready(val contacts: List<CardDavClient.VCardContact>) : Ui()
        data object NotEnabled : Ui()
        data class Error(val message: String) : Ui()
    }

    private val _ui = MutableStateFlow<Ui>(Ui.Loading)
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _ui.value = Ui.Loading
            val acc = accountRepository.accounts().firstOrNull { !it.needsReauth }
            if (acc == null) {
                _ui.value = Ui.NotEnabled
                return@launch
            }
            val cred = try { accountRepository.credentialFor(acc) } catch (t: Throwable) {
                _ui.value = Ui.Error(cfd.invokeil.mail.core.common.normalize(t).detail)
                return@launch
            }
            val secret = when (cred) {
                is cfd.invokeil.mail.data.remote.jmap.JmapClient.Credential.Bearer -> cred.token
                is cfd.invokeil.mail.data.remote.jmap.JmapClient.Credential.Basic -> cred.password
            }
            val state = withContext(Dispatchers.IO) {
                cardDavClient.fetchContacts(acc.serverUrl, acc.email, secret)
            }
            when (state) {
                is CardDavClient.CardDavState.Ready -> {
                    cache.replace(state.contacts)
                    _ui.value = Ui.Ready(state.contacts)
                }
                is CardDavClient.CardDavState.NotEnabled -> _ui.value = Ui.NotEnabled
                is CardDavClient.CardDavState.Error -> _ui.value = Ui.Error(state.message)
            }
        }
    }
}

@Composable
fun ContactsScreen(nav: NavController) {
    val vm: ContactsViewModel = hiltViewModel()
    val ui by vm.ui.collectAsState()
    val x = LocalDaklyExtraColors.current
    var query by remember { mutableStateOf("") }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        SettingsHeader("Contacts", onBack = { nav.popBackStack() }, subtitle = "CardDAV · from your server")

        Column(Modifier.padding(horizontal = 20.dp)) {
            DaklyTextField(
                label = "",
                value = query,
                onValueChange = { query = it },
                placeholder = "Search contacts",
                leadingIcon = IconsDakly.search,
            )
        }
        Spacer(Modifier.height(8.dp))

        when (val state = ui) {
            is ContactsViewModel.Ui.Loading -> Column(Modifier.weight(1f)) { InboxSkeleton(rows = 4) }
            is ContactsViewModel.Ui.NotEnabled -> Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                NotEnabledState(
                    feature = "Contacts",
                    explanation = "CardDAV is disabled or gated on your Mailflare server. An admin can enable DAV access (address books); Dakly then reads contacts with your existing sign-in.",
                )
            }
            is ContactsViewModel.Ui.Error -> Column(Modifier.weight(1f)) {
                Spacer(Modifier.height(12.dp))
                ErrorCard(state.message) { vm.load() }
            }
            is ContactsViewModel.Ui.Ready -> {
                val filtered = state.contacts.filter {
                    query.isBlank() || it.fn.contains(query, ignoreCase = true) ||
                        it.emails.any { e -> e.contains(query, ignoreCase = true) }
                }.sortedBy { it.fn }
                LazyColumn(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (filtered.isEmpty()) {
                        item {
                            DaklyCard {
                                Text(
                                    if (state.contacts.isEmpty()) "No contacts found on the server"
                                    else "No contacts match \"${query}\"",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = x.textSecondary,
                                    modifier = Modifier.padding(20.dp),
                                )
                            }
                        }
                    }
                    items(filtered.distinctBy { it.uid }, key = { it.uid }) { contact ->
                        DaklyCard {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { nav.navigate(Routes.contactDetail(contact.uid)) }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                InitialAvatar(contact.fn, contact.emails.firstOrNull(), 44)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(contact.fn, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                    contact.emails.firstOrNull()?.let {
                                        Text(it, style = MaterialTheme.typography.bodySmall, color = x.textSecondary, maxLines = 1)
                                    }
                                }
                                contact.emails.firstOrNull()?.let {
                                    Icon(IconsDakly.mail, contentDescription = "Email", tint = x.textTertiary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }
}

/**
 * Screen 28 — Contact detail. Real vCard fields; mail action opens compose;
 * call action opens the dialer (both real intents — no in-app phone).
 */
@HiltViewModel
class ContactDetailViewModel @Inject constructor(
    stateHandle: androidx.lifecycle.SavedStateHandle,
    contactsCache: ContactsCache,
) : ViewModel() {
    private val uid: String = stateHandle.get<String>("contactId") ?: ""
    val contact: CardDavClient.VCardContact? = contactsCache.byUid(uid)
}

@Composable
fun ContactDetailScreen(nav: NavController, contactId: String) {
    val vm: ContactDetailViewModel = hiltViewModel()
    val contact = vm.contact
    val x = LocalDaklyExtraColors.current
    val context = LocalContext.current

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        SettingsHeader("Contact", onBack = { nav.popBackStack() })

        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (contact == null) {
                DaklyCard {
                    Text(
                        "This contact isn't cached anymore. Go back to the list and reload.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = x.textSecondary,
                        modifier = Modifier.padding(20.dp),
                    )
                }
            } else {
                DaklyCard {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        InitialAvatar(contact.fn, contact.emails.firstOrNull(), 64)
                        Spacer(Modifier.height(12.dp))
                        Text(contact.fn, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                        contact.org?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = x.textSecondary) }
                    }
                }

                if (contact.emails.isNotEmpty()) {
                    Section("Email")
                    DaklyCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            contact.emails.forEach { email ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                                    TextButtonDakly("Mail") { nav.navigate(Routes.COMPOSE) }
                                }
                            }
                        }
                    }
                }

                if (contact.phones.isNotEmpty()) {
                    Section("Phone")
                    DaklyCard {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            contact.phones.forEach { phone ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(phone, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
                                    TextButtonDakly("Call") {
                                        runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${phone.filter { c -> c.isDigit() || c == '+' }}"))) }
                                    }
                                }
                            }
                        }
                    }
                }

                contact.note?.let {
                    Section("Notes")
                    DaklyCard {
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(16.dp))
                    }
                }

                UpcomingState(
                    "Contact editing",
                    "CardDAV writes (new and edited contacts) come with full DAV support. Reading works today when your server exposes it.",
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Section(title: String) {
    val x = LocalDaklyExtraColors.current
    Text(
        title.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = x.textSecondary,
        modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp),
    )
}
