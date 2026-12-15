package cfd.invokeil.mail.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import cfd.invokeil.mail.core.datastore.DaklyAccent

/**
 * All color tokens, verbatim from DESIGN_SYSTEM.md. Light is the primary look;
 * dark/AMOLED are customization options; accents swap the token set.
 */
/** Common surface set shared by Dark and Amoled (theme bgLike selection). */
interface DaklySurfaces {
    val bg: Color
    val surfaceCard: Color
    val surfaceRaised: Color
    val surfaceSunken: Color
}

object DaklyColors {

    // ------------------------------------------------- brand gradient (1.1)
    val brandCyan = Color(0xFF00E5FF)
    val brandBlue = Color(0xFF0A5AF6)
    val brandDeepBlue = Color(0xFF0414F0)

    fun brandGradient(accent: DaklyAccent): Brush = when (accent) {
        DaklyAccent.DAKLY -> Brush.linearGradient(listOf(brandCyan, brandBlue, brandDeepBlue))
        DaklyAccent.EMERALD -> Brush.linearGradient(listOf(Color(0xFF34D399), Color(0xFF0E9F6E), Color(0xFF065F46)))
        DaklyAccent.VIOLET -> Brush.linearGradient(listOf(Color(0xFFB79CFF), Color(0xFF7C5CFC), Color(0xFF4C1D95)))
        DaklyAccent.AMBER -> Brush.linearGradient(listOf(Color(0xFFFBBF24), Color(0xFFD97706), Color(0xFF92400E)))
        DaklyAccent.ROSE -> Brush.linearGradient(listOf(Color(0xFFFB7185), Color(0xFFE11D63), Color(0xFF881337)))
        DaklyAccent.MONOCHROME -> Brush.linearGradient(listOf(Color(0xFF3A4048), Color(0xFF0B0D10), Color(0xFF0B0D10)))
    }

    // ------------------------------------------------- light (1.2)
    object Light {
        val bg = Color(0xFFF4F5F7)
        val surfaceCard = Color(0xFFFFFFFF)
        val surfaceRaised = Color(0xFFFFFFFF)
        val surfaceSunken = Color(0xFFECEEF1)
        val textPrimary = Color(0xFF0B0D10)
        val textSecondary = Color(0xFF6B7280)
        val textTertiary = Color(0xFF9AA1AB)
        val divider = Color(0xFFE7E9ED)
        val navPill = Color(0xFF0B0D10)
        val navOnPill = Color(0xFFFFFFFF)
        val navOnPillMuted = Color(0xFF8A919C)
        val badgeUnread = Color(0xFFE5484D)
        val badgeNew = Color(0xFF0E7A3E)
        val smartPillBg = Color(0xFFDCE9FB)
        val smartPillText = Color(0xFF1D3A5F)
        val success = Color(0xFF0E7A3E)
        val warning = Color(0xFFB7791F)
        val error = Color(0xFFD92D20)
        val swipeArchive = Color(0xFF0E7A3E)
        val swipeFlag = Color(0xFFF59E0B)
        val swipeTrash = Color(0xFFE5484D)
        val swipeRead = Color(0xFF0A5AF6)
        val swipeMove = Color(0xFF7C5CFC)
        val snackbarAction = Color(0xFF7FE6FF)
    }

    // ------------------------------------------------- dark (1.4)
    object Dark : DaklySurfaces {
        override val bg = Color(0xFF0A0C10)
        override val surfaceCard = Color(0xFF15181E)
        override val surfaceRaised = Color(0xFF1C2027)
        override val surfaceSunken = Color(0xFF1C2027)
        val textPrimary = Color(0xFFF5F7FA)
        val textSecondary = Color(0xFF9AA3AF)
        val textTertiary = Color(0xFF646D7A)
        val divider = Color(0xFF232830)
        val navPill = Color(0xFF1C2027)
        val navOnPill = Color(0xFFFFFFFF)
        val navOnPillMuted = Color(0xFF8A919C)
        val badgeUnread = Color(0xFFE5484D)
        val badgeNew = Color(0xFF12874A)
        val smartPillBg = Color(0xFF16324F)
        val smartPillText = Color(0xFFB9D6F5)
        val success = Color(0xFF12874A)
        val warning = Color(0xFFB7791F)
        val error = Color(0xFFD92D20)
        val swipeArchive = Color(0xFF0E7A3E)
        val swipeFlag = Color(0xFFF59E0B)
        val swipeTrash = Color(0xFFE5484D)
        val swipeRead = Color(0xFF0A5AF6)
        val swipeMove = Color(0xFF7C5CFC)
        val snackbarAction = Color(0xFF7FE6FF)
    }

    // ------------------------------------------------- AMOLED (1.5)
    object Amoled : DaklySurfaces {
        override val bg = Color(0xFF000000)
        override val surfaceCard = Color(0xFF0B0D10)
        override val surfaceRaised = Color(0xFF12151A)
        override val surfaceSunken = Color(0xFF12151A)
    }

    // ------------------------------------------------- accents (1.6)
    data class AccentSet(
        val solid: Color,
        val solidOn: Color = Color.White,
        val containerTint: Color,
        val onContainerTint: Color = Color.White,
    )

    fun accentSet(accent: DaklyAccent, dark: Boolean): AccentSet = when (accent) {
        DaklyAccent.DAKLY -> AccentSet(
            solid = brandBlue,
            containerTint = Color(0xFF0A5AF6).copy(alpha = 0.10f),
        )
        DaklyAccent.EMERALD -> AccentSet(
            solid = Color(0xFF0E9F6E),
            containerTint = Color(0xFF0E9F6E).copy(alpha = 0.10f),
        )
        DaklyAccent.VIOLET -> AccentSet(
            solid = Color(0xFF7C5CFC),
            containerTint = Color(0xFF7C5CFC).copy(alpha = 0.10f),
        )
        DaklyAccent.AMBER -> AccentSet(
            solid = Color(0xFFD97706),
            containerTint = Color(0xFFD97706).copy(alpha = 0.10f),
        )
        DaklyAccent.ROSE -> AccentSet(
            solid = Color(0xFFE11D63),
            containerTint = Color(0xFFE11D63).copy(alpha = 0.10f),
        )
        DaklyAccent.MONOCHROME -> AccentSet(
            solid = if (dark) Color(0xFFF5F7FA) else Color(0xFF0B0D10),
            solidOn = if (dark) Color(0xFF0B0D10) else Color.White,
            containerTint = (if (dark) Color(0xFFF5F7FA) else Color(0xFF0B0D10)).copy(alpha = 0.08f),
            onContainerTint = if (dark) Color(0xFF0B0D10) else Color.White,
        )
    }
}

/**
 * Extended tokens that Material's ColorScheme doesn't carry; provided through
 * a CompositionLocal so feature code never hard-codes colors.
 */
@Immutable
data class DaklyExtraColors(
    // surfaces
    val surfaceSunken: Color,
    val surfaceRaised: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val divider: Color,
    // nav
    val navPill: Color,
    val navOnPill: Color,
    val navOnPillMuted: Color,
    val badgeUnread: Color,
    val badgeNew: Color,
    // pills
    val smartPillBg: Color,
    val smartPillText: Color,
    // semantic
    val success: Color,
    val warning: Color,
    val error: Color,
    val snackbarAction: Color,
    // swipe
    val swipeArchive: Color,
    val swipeFlag: Color,
    val swipeTrash: Color,
    val swipeRead: Color,
    val swipeMove: Color,
    // accent
    val accentSolid: Color,
    val onAccentSolid: Color,
    val accentContainerTint: Color,
    val onAccentContainerTint: Color,
    val brandGradient: Brush,
)
