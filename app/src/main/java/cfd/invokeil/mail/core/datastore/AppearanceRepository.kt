package cfd.invokeil.mail.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton

/** App-lifetime coroutine scope for settings StateFlows. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AppScope

/**
 * Every customization variable from DESIGN_SYSTEM §7 — applied app-wide,
 * live, no "Apply" button anywhere (per owner decision).
 */
data class AppearanceSettings(
    val theme: DaklyThemeMode = DaklyThemeMode.LIGHT,
    val accent: DaklyAccent = DaklyAccent.DAKLY,
    val density: DaklyDensity = DaklyDensity.COMFORTABLE,
    val showPriority: Boolean = true,
    val showCategories: Boolean = true,
    val showAvatars: Boolean = true,
    val previewLines: Int = 1,
    val fontScale: Float = 1.0f,
    val cornerStyle: DaklyCorner = DaklyCorner.DEFAULT,
    val navStyle: DaklyNavStyle = DaklyNavStyle.ICONS,
    val swipeRightShort: SwipeAction = SwipeAction.ARCHIVE,
    val swipeRightLong: SwipeAction = SwipeAction.FLAG,
    val swipeLeftShort: SwipeAction = SwipeAction.TRASH,
    val swipeLeftLong: SwipeAction = SwipeAction.MOVE,
    val undoSendSeconds: Int = 8,
    val confirmTrash: Boolean = false,
) {
    val cardRadiusDp: Int
        get() = when (cornerStyle) {
            DaklyCorner.SOFT -> 28
            DaklyCorner.DEFAULT -> 24
            DaklyCorner.SHARP -> 12
        }
    val rowPaddingDp: Int get() = if (density == DaklyDensity.COMFORTABLE) 14 else 10
    val avatarSizeDp: Int get() = if (density == DaklyDensity.COMFORTABLE) 44 else 38
}

enum class DaklyThemeMode { LIGHT, DARK, SYSTEM, AMOLED }
enum class DaklyAccent { DAKLY, EMERALD, VIOLET, AMBER, ROSE, MONOCHROME }
enum class DaklyDensity { COMFORTABLE, COMPACT }
enum class DaklyCorner { SOFT, DEFAULT, SHARP }
enum class DaklyNavStyle { ICONS, LABELED, HIDDEN }
enum class SwipeAction { ARCHIVE, FLAG, TRASH, READ, MOVE, NONE }

@Singleton
class AppearanceRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @AppScope private val scope: CoroutineScope,
) {
    private object K {
        val THEME = intPreferencesKey("theme_mode")
        val ACCENT = intPreferencesKey("accent")
        val DENSITY = intPreferencesKey("density")
        val PRIORITY = booleanPreferencesKey("show_priority")
        val CATEGORIES = booleanPreferencesKey("show_categories")
        val AVATARS = booleanPreferencesKey("show_avatars")
        val PREVIEW_LINES = intPreferencesKey("preview_lines")
        val FONT_SCALE = floatPreferencesKey("font_scale")
        val CORNER = intPreferencesKey("corner_style")
        val NAV_STYLE = intPreferencesKey("nav_style")
        val SWIPE_RS = intPreferencesKey("swipe_right_short")
        val SWIPE_RL = intPreferencesKey("swipe_right_long")
        val SWIPE_LS = intPreferencesKey("swipe_left_short")
        val SWIPE_LL = intPreferencesKey("swipe_left_long")
        val UNDO_SEND = intPreferencesKey("undo_send_seconds")
        val CONFIRM_TRASH = booleanPreferencesKey("confirm_trash")
    }

    // Initial value must never throw: a corrupted/locked preferences file would
    // otherwise crash at construction (Hilt injection) on EVERY launch.
    private val defaults = AppearanceSettings()

    val settings: StateFlow<AppearanceSettings> = dataStore.data
        .catch { emit(emptyPreferences()) }
        .map { p -> read(p) }
        .stateIn(scope, SharingStarted.Eagerly, try { runBlocking { read(dataStore.data.first()) } } catch (t: Throwable) { defaults })

    private fun read(p: Preferences): AppearanceSettings = AppearanceSettings(
        theme = enumOr(DaklyThemeMode.LIGHT, p[K.THEME]),
        accent = enumOr(DaklyAccent.DAKLY, p[K.ACCENT]),
        density = enumOr(DaklyDensity.COMFORTABLE, p[K.DENSITY]),
        showPriority = p[K.PRIORITY] ?: true,
        showCategories = p[K.CATEGORIES] ?: true,
        showAvatars = p[K.AVATARS] ?: true,
        previewLines = p[K.PREVIEW_LINES] ?: 1,
        fontScale = p[K.FONT_SCALE] ?: 1.0f,
        cornerStyle = enumOr(DaklyCorner.DEFAULT, p[K.CORNER]),
        navStyle = enumOr(DaklyNavStyle.ICONS, p[K.NAV_STYLE]),
        swipeRightShort = enumOr(defaults.swipeRightShort, p[K.SWIPE_RS]),
        swipeRightLong = enumOr(defaults.swipeRightLong, p[K.SWIPE_RL]),
        swipeLeftShort = enumOr(defaults.swipeLeftShort, p[K.SWIPE_LS]),
        swipeLeftLong = enumOr(defaults.swipeLeftLong, p[K.SWIPE_LL]),
        undoSendSeconds = p[K.UNDO_SEND] ?: 8,
        confirmTrash = p[K.CONFIRM_TRASH] ?: false,
    )

    private inline fun <reified E : Enum<E>> enumOr(def: E, ord: Int?): E =
        if (ord == null) def else enumValues<E>().getOrNull(ord) ?: def

    val cached: AppearanceSettings
        get() = settings.value

    /** Blocking initial read for the theme root (fast, tiny file). Never throws. */
    fun snapshotBlocking(): AppearanceSettings = runBlocking {
        runCatching { read(dataStore.data.first()) }.getOrDefault(defaults)
    }

    suspend fun update(transform: (AppearanceSettings) -> AppearanceSettings) {
        dataStore.edit { p ->
            val new = transform(read(p))
            p[K.THEME] = new.theme.ordinal
            p[K.ACCENT] = new.accent.ordinal
            p[K.DENSITY] = new.density.ordinal
            p[K.PRIORITY] = new.showPriority
            p[K.CATEGORIES] = new.showCategories
            p[K.AVATARS] = new.showAvatars
            p[K.PREVIEW_LINES] = new.previewLines
            p[K.FONT_SCALE] = new.fontScale
            p[K.CORNER] = new.cornerStyle.ordinal
            p[K.NAV_STYLE] = new.navStyle.ordinal
            p[K.SWIPE_RS] = new.swipeRightShort.ordinal
            p[K.SWIPE_RL] = new.swipeRightLong.ordinal
            p[K.SWIPE_LS] = new.swipeLeftShort.ordinal
            p[K.SWIPE_LL] = new.swipeLeftLong.ordinal
            p[K.UNDO_SEND] = new.undoSendSeconds
            p[K.CONFIRM_TRASH] = new.confirmTrash
        }
    }

    suspend fun resetToDefaults() {
        dataStore.edit { it.clear() }
    }
}
