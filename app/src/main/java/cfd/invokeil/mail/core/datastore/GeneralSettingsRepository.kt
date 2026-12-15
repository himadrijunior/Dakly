package cfd.invokeil.mail.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking

import javax.inject.Inject
import javax.inject.Singleton

/**
 * App-level (non-appearance) settings: app lock, remote image policy, sync
 * interval, notification preferences. Per-account prefs that live on the
 * AccountEntity stay in Room.
 */
data class GeneralSettings(
    val appLockEnabled: Boolean = false,
    val appLockTimeoutMinutes: Int = 0, // 0 = immediately
    val remoteImagesPolicy: ImagesPolicy = ImagesPolicy.BLOCK,
    val imagesAlwaysFrom: Set<String> = emptySet(), // sender address exceptions
    val syncIntervalMinutes: Int = 15,
    val notifyEnabled: Boolean = true,
    val notifyPreview: NotifyPreview = NotifyPreview.SENDER_SUBJECT,
    val notifyFor: NotifyScope = NotifyScope.ALL,
) {
    companion object {
        val SYNC_OPTIONS = listOf(15, 30, 60, 180, 720)
    }
}

enum class ImagesPolicy { BLOCK, ASK, LOAD }
enum class NotifyPreview { SENDER_SUBJECT, SENDER_ONLY, NONE }
enum class NotifyScope { ALL, PRIORITY, NONE }

@Singleton
class GeneralSettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @AppScope private val scope: CoroutineScope,
) {
    private object K {
        val APP_LOCK = booleanPreferencesKey("app_lock_enabled")
        val APP_LOCK_TIMEOUT = intPreferencesKey("app_lock_timeout_min")
        val IMAGES_POLICY = intPreferencesKey("remote_images_policy")
        val IMAGES_ALWAYS = androidx.datastore.preferences.core.stringSetPreferencesKey("images_always_from")
        val SYNC_INTERVAL = intPreferencesKey("sync_interval_minutes")
        val NOTIFY_ENABLED = booleanPreferencesKey("notify_enabled")
        val NOTIFY_PREVIEW = intPreferencesKey("notify_preview")
        val NOTIFY_SCOPE = intPreferencesKey("notify_scope")
    }

    private fun read(p: Preferences): GeneralSettings {
        val d = GeneralSettings()
        return GeneralSettings(
            appLockEnabled = p[K.APP_LOCK] ?: false,
            appLockTimeoutMinutes = p[K.APP_LOCK_TIMEOUT] ?: 0,
            remoteImagesPolicy = enumOr(ImagesPolicy.BLOCK, p[K.IMAGES_POLICY]),
            imagesAlwaysFrom = p[K.IMAGES_ALWAYS] ?: emptySet(),
            syncIntervalMinutes = p[K.SYNC_INTERVAL] ?: 15,
            notifyEnabled = p[K.NOTIFY_ENABLED] ?: true,
            notifyPreview = enumOr(NotifyPreview.SENDER_SUBJECT, p[K.NOTIFY_PREVIEW]),
            notifyFor = enumOr(NotifyScope.ALL, p[K.NOTIFY_SCOPE]),
        )
    }

    private inline fun <reified E : Enum<E>> enumOr(def: E, ord: Int?): E =
        if (ord == null) def else enumValues<E>().getOrNull(ord) ?: def

    val settings: StateFlow<GeneralSettings> = dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { read(it) }
        .stateIn(scope, SharingStarted.Eagerly, try { runBlocking { read(dataStore.data.first()) } } catch (t: Throwable) { GeneralSettings() })

    val cached: GeneralSettings get() = settings.value

    suspend fun update(transform: (GeneralSettings) -> GeneralSettings) {
        dataStore.edit { p ->
            val new = transform(read(p))
            p[K.APP_LOCK] = new.appLockEnabled
            p[K.APP_LOCK_TIMEOUT] = new.appLockTimeoutMinutes
            p[K.IMAGES_POLICY] = new.remoteImagesPolicy.ordinal
            p[K.IMAGES_ALWAYS] = new.imagesAlwaysFrom
            p[K.SYNC_INTERVAL] = new.syncIntervalMinutes
            p[K.NOTIFY_ENABLED] = new.notifyEnabled
            p[K.NOTIFY_PREVIEW] = new.notifyPreview.ordinal
            p[K.NOTIFY_SCOPE] = new.notifyFor.ordinal
        }
    }
}
