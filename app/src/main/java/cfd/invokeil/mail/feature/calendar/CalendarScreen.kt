package cfd.invokeil.mail.feature.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import cfd.invokeil.mail.core.common.TimeFormat
import cfd.invokeil.mail.data.remote.rest.CalDavClient
import cfd.invokeil.mail.data.repository.AccountRepository
import cfd.invokeil.mail.ui.components.DaklyCard
import cfd.invokeil.mail.ui.components.ErrorCard
import cfd.invokeil.mail.ui.components.IconsDakly
import cfd.invokeil.mail.ui.components.InboxSkeleton
import cfd.invokeil.mail.ui.components.NotEnabledState
import cfd.invokeil.mail.ui.components.SettingsHeader
import cfd.invokeil.mail.ui.components.TextButtonDakly
import cfd.invokeil.mail.ui.navigation.Routes
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/** In-memory event cache so the detail screen can look events up by uid. */
@Singleton
class CalendarCache @Inject constructor() {
    val events = mutableListOf<CalDavClient.VEvent>()

    fun replace(list: List<CalDavClient.VEvent>) {
        events.clear()
        events.addAll(list)
    }

    fun byUid(uid: String): CalDavClient.VEvent? = events.firstOrNull { it.uid == uid }
}

/**
 * Screen 25 — Calendar month & agenda. REAL CalDAV (RFC 4791) with honest
 * degradation: if DAV is disabled on the server (admin-gated on Mailflare),
 * the "Not enabled on this server" state shows — never fake events.
 */
@HiltViewModel
class CalendarViewModel @Inject constructor(
    private val accountRepository: AccountRepository,
    private val calDavClient: CalDavClient,
    private val cache: CalendarCache,
) : ViewModel() {

    sealed class Ui {
        data object Loading : Ui()
        data class Ready(val events: List<CalDavClient.VEvent>) : Ui()
        data object NotEnabled : Ui()
        data class Error(val message: String) : Ui()
    }

    private val _ui = MutableStateFlow<Ui>(Ui.Loading)
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    private val _month = MutableStateFlow(YearMonth.now())
    val month: StateFlow<YearMonth> = _month.asStateFlow()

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
            // Keystore loss → SecretStore unavailable → Unauthorized. Route to
            // the honest error state instead of crashing the process.
            val cred = try { accountRepository.credentialFor(acc) } catch (t: Throwable) {
                _ui.value = Ui.Error(cfd.invokeil.mail.core.common.normalize(t).detail)
                return@launch
            }
            val secret = when (cred) {
                is cfd.invokeil.mail.data.remote.jmap.JmapClient.Credential.Bearer -> cred.token
                is cfd.invokeil.mail.data.remote.jmap.JmapClient.Credential.Basic -> cred.password
            }
            val m = _month.value
            val zone = ZoneId.systemDefault()
            val from = m.atDay(1).atStartOfDay(zone).toInstant()
            val to = m.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant()
            when (val state = calDavClient.fetchEvents(acc.serverUrl, acc.email, secret, from, to)) {
                is CalDavClient.CalDavState.Ready -> {
                    cache.replace(state.events)
                    _ui.value = Ui.Ready(state.events)
                }
                is CalDavClient.CalDavState.NotEnabled -> _ui.value = Ui.NotEnabled
                is CalDavClient.CalDavState.Error -> _ui.value = Ui.Error(state.message)
            }
        }
    }

    fun shiftMonth(delta: Long) {
        _month.value = _month.value.plusMonths(delta)
        load()
    }

    fun today() {
        _month.value = YearMonth.now()
        load()
    }
}

@Composable
fun CalendarScreen(nav: NavController) {
    val vm: CalendarViewModel = hiltViewModel()
    val ui by vm.ui.collectAsState()
    val month by vm.month.collectAsState()
    val x = LocalDaklyExtraColors.current
    var selectedDay by remember(month) { mutableStateOf(LocalDate.now()) }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
        SettingsHeader(
            title = "${month.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${month.year}",
            subtitle = "CalDAV · month & agenda",
            onBack = { nav.popBackStack() },
            trailing = {
                TextButtonDakly("Today", onClick = { vm.today(); selectedDay = LocalDate.now() })
            },
        )

        when (val state = ui) {
            is CalendarViewModel.Ui.Loading -> {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { InboxSkeleton(rows = 3) }
            }
            is CalendarViewModel.Ui.NotEnabled -> {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                    Spacer(Modifier.height(24.dp))
                    NotEnabledState(
                        feature = "Calendar",
                        explanation = "Your Mailflare server has CalDAV disabled or gated. An admin can enable DAV access (calendars) on the server; Dakly reads it with your existing sign-in — no extra cloud.",
                    )
                }
            }
            is CalendarViewModel.Ui.Error -> {
                Column(Modifier.weight(1f)) {
                    Spacer(Modifier.height(16.dp))
                    ErrorCard(state.message) { vm.load() }
                }
            }
            is CalendarViewModel.Ui.Ready -> {
                MonthGrid(
                    month = month,
                    events = state.events,
                    selected = selectedDay,
                    onPick = { selectedDay = it },
                    onShift = { vm.shiftMonth(it) },
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Agenda · ${selectedDay.dayOfWeek.name.lowercase().replaceFirstChar { it.uppercase() }}, ${selectedDay.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${selectedDay.dayOfMonth}",
                    style = MaterialTheme.typography.labelLarge,
                    color = x.textSecondary,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
                val dayEvents = state.events
                    .filter { Instant.ofEpochMilli(it.start).atZone(ZoneId.systemDefault()).toLocalDate() == selectedDay }
                    .sortedBy { it.start }
                LazyColumn(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (dayEvents.isEmpty()) {
                        item {
                            DaklyCard {
                                Text(
                                    "No events",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = x.textSecondary,
                                    modifier = Modifier.padding(20.dp),
                                )
                            }
                        }
                    }
                    // Synthetic uids can collide (UID-less events with same start+summary);
                    // duplicate LazyColumn keys crash recomposition.
                    items(dayEvents.distinctBy { it.uid }, key = { it.uid }) { ev ->
                        DaklyCard {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { nav.navigate(Routes.eventDetail(ev.uid)) }
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(x.accentSolid),
                                )
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(ev.summary, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                    ev.location?.let {
                                        Text(it, style = MaterialTheme.typography.bodySmall, color = x.textSecondary, maxLines = 1)
                                    }
                                }
                                Text(
                                    TimeFormat.rowTime(ev.start),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = x.textSecondary,
                                )
                            }
                        }
                    }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    events: List<CalDavClient.VEvent>,
    selected: LocalDate,
    onPick: (LocalDate) -> Unit,
    onShift: (Long) -> Unit,
) {
    val x = LocalDaklyExtraColors.current
    val zone = ZoneId.systemDefault()
    val daysWithEvents = events
        .map { Instant.ofEpochMilli(it.start).atZone(zone).toLocalDate() }
        .toSet()

    Column(Modifier.padding(horizontal = 20.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                IconsDakly.more,
                contentDescription = "Previous month",
                tint = x.textSecondary,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onShift(-1) }
                    .padding(8.dp)
                    .size(18.dp),
            )
            Text(
                "${month.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${month.year}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Icon(
                IconsDakly.chevron,
                contentDescription = "Next month",
                tint = x.textSecondary,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onShift(1) }
                    .padding(8.dp)
                    .size(18.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = x.textTertiary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        val firstMondaySlot = month.atDay(1).dayOfWeek.value - 1 // Monday-first grid
        val cells = List(firstMondaySlot) { null } + (1..month.lengthOfMonth()).map { month.atDay(it) }
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (day != null) {
                            val isToday = day == LocalDate.now()
                            val hasEvent = day in daysWithEvents
                            Box(
                                modifier = Modifier
                                    .padding(vertical = 5.dp)
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        when {
                                            day == selected -> x.accentSolid
                                            isToday -> x.surfaceSunken
                                            else -> androidx.compose.ui.graphics.Color.Transparent
                                        },
                                    )
                                    .clickable { onPick(day) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        "${day.dayOfMonth}",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (isToday || day == selected) FontWeight.SemiBold else FontWeight.Medium,
                                        ),
                                        color = if (day == selected) x.onAccentSolid else MaterialTheme.colorScheme.onBackground,
                                    )
                                    Box(
                                        Modifier
                                            .padding(top = 2.dp)
                                            .size(4.dp)
                                            .clip(CircleShape)
                                            .background(if (hasEvent) x.accentSolid else androidx.compose.ui.graphics.Color.Transparent),
                                    )
                                }
                            }
                        }
                    }
                }
                // pad trailing empty cells to keep row height
                repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * Screen 26 — Calendar event detail (view-only in v1; editing needs a
 * write-scope calendar key, which Dakly doesn't have yet — honest states,
 * no fake edit).
 */
@HiltViewModel
class EventDetailViewModel @Inject constructor(
    stateHandle: androidx.lifecycle.SavedStateHandle,
    private val calCache: CalendarCache,
) : ViewModel() {
    private val eventId: String = stateHandle.get<String>("eventId") ?: ""
    val event: CalDavClient.VEvent? = calCache.byUid(eventId)
}

@Composable
fun EventDetailScreen(nav: NavController, eventId: String) {
    val x = LocalDaklyExtraColors.current
    val vm: EventDetailViewModel = hiltViewModel()
    val ev = vm.event

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState()),
    ) {
        SettingsHeader("Event", onBack = { nav.popBackStack() })

        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (ev == null) {
                DaklyCard {
                    Text(
                        "This event isn't cached anymore. Go back to the calendar and reload.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = x.textSecondary,
                        modifier = Modifier.padding(20.dp),
                    )
                }
            } else {
                DaklyCard {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(ev.summary, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(IconsDakly.calendar, contentDescription = null, tint = x.accentSolid, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(
                                "${TimeFormat.fullDate(ev.start)} · ${TimeFormat.rowTime(ev.start)} – ${TimeFormat.rowTime(ev.end)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = x.textSecondary,
                            )
                        }
                        ev.location?.let {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(IconsDakly.dns, contentDescription = null, tint = x.textSecondary, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(10.dp))
                                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        ev.description?.let {
                            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }

                if (ev.attendees.isNotEmpty()) {
                    DaklyCard {
                        Column(Modifier.padding(20.dp)) {
                            Text("Attendees", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            Spacer(Modifier.height(8.dp))
                            ev.attendees.forEach {
                                Text(it, style = MaterialTheme.typography.bodyMedium, color = x.textSecondary)
                            }
                        }
                    }
                }

                DaklyCard {
                    Row(Modifier.padding(16.dp)) {
                        Icon(IconsDakly.info, contentDescription = null, tint = x.textSecondary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "Editing and reminders need a calendar-write key — coming with full calendar support.",
                            style = MaterialTheme.typography.bodySmall,
                            color = x.textSecondary,
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
