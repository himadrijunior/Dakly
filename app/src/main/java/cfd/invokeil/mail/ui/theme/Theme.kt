package cfd.invokeil.mail.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import cfd.invokeil.mail.core.datastore.AppearanceSettings
import cfd.invokeil.mail.core.datastore.DaklyThemeMode

/**
 * DaklyTheme: Material3 scheme per theme mode + extended token locals
 * (DaklyExtraColors / DaklyShapeExtras / DaklyTypeExtras). No hard-coded
 * colors in feature code — everything flows from here + appearance settings.
 * Logo/brand gradient NEVER recolors (DESIGN_SYSTEM §1.6).
 */
val LocalDaklyExtraColors = staticCompositionLocalOf { buildExtra(dark = false, amoled = false) }
val LocalDaklyShapes = staticCompositionLocalOf { shapeExtras(24) }
val LocalDaklyTypeExtras = staticCompositionLocalOf { daklyTypeExtras(1.0f) }
val LocalAppearance = staticCompositionLocalOf { AppearanceSettings() }

data class DaklyShapeExtras(
    val card: RoundedCornerShape,
    val sheet: RoundedCornerShape,
    val chip: RoundedCornerShape,
    val input: RoundedCornerShape,
    val button: RoundedCornerShape,
)

private fun shapeExtras(cardRadius: Int) = DaklyShapeExtras(
    card = RoundedCornerShape(cardRadius.dp),
    sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    chip = RoundedCornerShape(50),
    input = RoundedCornerShape(16.dp),
    button = RoundedCornerShape(16.dp),
)

private fun buildExtra(dark: Boolean, amoled: Boolean): DaklyExtraColors {
    val accent = DaklyColors.accentSet(
        cfd.invokeil.mail.core.datastore.DaklyAccent.DAKLY, dark = dark)
    val l = DaklyColors.Light
    val d = DaklyColors.Dark
    val amoledColors = DaklyColors.Amoled
    val bgLike = if (amoled) amoledColors else d
    return DaklyExtraColors(
        surfaceSunken = if (dark) bgLike.surfaceSunken else l.surfaceSunken,
        surfaceRaised = if (dark) bgLike.surfaceRaised else l.surfaceRaised,
        textSecondary = if (dark) d.textSecondary else l.textSecondary,
        textTertiary = if (dark) d.textTertiary else l.textTertiary,
        divider = if (dark) d.divider else l.divider,
        navPill = if (dark) d.navPill else l.navPill,
        navOnPill = d.navOnPill,
        navOnPillMuted = d.navOnPillMuted,
        badgeUnread = l.badgeUnread,           // red badge stays fixed across accents (meaning)
        badgeNew = if (dark) d.badgeNew else l.badgeNew, // green "N new" stays fixed
        smartPillBg = if (dark) d.smartPillBg else l.smartPillBg,
        smartPillText = if (dark) d.smartPillText else l.smartPillText,
        success = if (dark) d.success else l.success,
        warning = l.warning,
        error = l.error,
        snackbarAction = l.snackbarAction,
        swipeArchive = l.swipeArchive,
        swipeFlag = l.swipeFlag,
        swipeTrash = l.swipeTrash,
        swipeRead = l.swipeRead,
        swipeMove = l.swipeMove,
        accentSolid = accent.solid,
        onAccentSolid = accent.solidOn,
        accentContainerTint = accent.containerTint,
        onAccentContainerTint = accent.onContainerTint,
        brandGradient = DaklyColors.brandGradient(cfd.invokeil.mail.core.datastore.DaklyAccent.DAKLY),
    )
}

private fun schemeFor(settings: AppearanceSettings, dark: Boolean, amoled: Boolean): ColorScheme {
    val accent = DaklyColors.accentSet(settings.accent, dark)
    val amoledColors = DaklyColors.Amoled
    val l = DaklyColors.Light
    val d = DaklyColors.Dark
    val bgLike = if (amoled) amoledColors else d
    return if (!dark) {
        lightColorScheme(
            primary = accent.solid,
            onPrimary = accent.solidOn,
            primaryContainer = accent.solid,
            onPrimaryContainer = accent.solidOn,
            secondary = DaklyColors.brandCyan,
            onSecondary = Color(0xFF05070D),
            background = l.bg,
            onBackground = l.textPrimary,
            surface = l.surfaceCard,
            onSurface = l.textPrimary,
            surfaceVariant = l.surfaceSunken,
            onSurfaceVariant = l.textSecondary,
            outline = l.divider,
            error = l.error,
            onError = Color.White,
        )
    } else {
        darkColorScheme(
            primary = accent.solid,
            onPrimary = accent.solidOn,
            primaryContainer = accent.solid,
            onPrimaryContainer = accent.solidOn,
            secondary = DaklyColors.brandCyan,
            onSecondary = Color(0xFF05070D),
            background = bgLike.bg,
            onBackground = d.textPrimary,
            surface = bgLike.surfaceCard,
            onSurface = d.textPrimary,
            surfaceVariant = bgLike.surfaceSunken,
            onSurfaceVariant = d.textSecondary,
            outline = d.divider,
            error = d.error,
            onError = Color(0xFF05070D),
        )
    }
}

@Composable
fun DaklyTheme(
    settings: AppearanceSettings,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (settings.theme) {
        DaklyThemeMode.LIGHT -> false
        DaklyThemeMode.DARK -> true
        DaklyThemeMode.SYSTEM -> systemDark
        DaklyThemeMode.AMOLED -> true
    }
    val amoled = settings.theme == DaklyThemeMode.AMOLED

    val scheme = schemeFor(settings, dark, amoled)
    val extras = buildExtra(dark, amoled)
    val accent = DaklyColors.accentSet(settings.accent, dark)
    // Accent recolors: primary CTA solid, selected chips, toggles, active
    // indicators, FAB, unread dot (DESIGN_SYSTEM 1.6). Fixed badges keep meaning.
    val accentScheme = scheme.copy(
        primary = accent.solid,
        onPrimary = accent.solidOn,
        primaryContainer = accent.solid,
        onPrimaryContainer = accent.solidOn,
    )
    val accentExtras = extras.copy(
        accentSolid = accent.solid,
        onAccentSolid = accent.solidOn,
        accentContainerTint = accent.containerTint,
        onAccentContainerTint = accent.onContainerTint,
    )

    val shapes = Shapes(
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(settings.cardRadiusDp.dp),
        large = RoundedCornerShape(settings.cardRadiusDp.dp),
    )
    val shapeExtras = shapeExtras(settings.cardRadiusDp)

    CompositionLocalProvider(
        LocalDaklyExtraColors provides accentExtras,
        LocalDaklyShapes provides shapeExtras,
        LocalDaklyTypeExtras provides daklyTypeExtras(settings.fontScale),
        LocalAppearance provides settings,
    ) {
        MaterialTheme(
            colorScheme = accentScheme,
            typography = daklyTypography(settings.fontScale),
            shapes = shapes,
            content = content,
        )
    }
}
