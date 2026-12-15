package cfd.invokeil.mail.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import cfd.invokeil.mail.R

/** Inter (bundled, OFL) per DESIGN_SYSTEM §2 — Regular/Medium/SemiBold/Bold + italic. */
val DaklyFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_italic, FontWeight.Normal, androidx.compose.ui.text.font.FontStyle.Italic),
)

/**
 * Type scale from DESIGN_SYSTEM §2, with the fontScale customization applied at
 * the theme root (0.9 / 1.0 / 1.1 / 1.2).
 */
fun daklyTypography(fontScale: Float): Typography {
    fun sp(v: Int) = (v * fontScale).sp
    fun sp(v: Float) = (v * fontScale).sp
    return Typography(
        displayLarge = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.Bold, fontSize = sp(34), lineHeight = sp(40)),
        displayMedium = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.Bold, fontSize = sp(28), lineHeight = sp(34)),
        titleLarge = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.Bold, fontSize = sp(24), lineHeight = sp(30)),
        titleMedium = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.SemiBold, fontSize = sp(18), lineHeight = sp(24)),
        titleSmall = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.SemiBold, fontSize = sp(16), lineHeight = sp(22)),
        bodyLarge = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.Normal, fontSize = sp(16), lineHeight = sp(24)),
        bodyMedium = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.Normal, fontSize = sp(15), lineHeight = sp(20)),
        bodySmall = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.Normal, fontSize = sp(14), lineHeight = sp(19)),
        labelLarge = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.Medium, fontSize = sp(15), lineHeight = sp(20)),
        labelMedium = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.Medium, fontSize = sp(14), lineHeight = sp(18)),
        labelSmall = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.Medium, fontSize = sp(12.5f), lineHeight = sp(16)),
    )
}

/** Non-M3 styles from the spec (row sender/subject/preview/time, badges, smart pill). */
data class DaklyTypeExtras(
    val rowSenderUnread: TextStyle,
    val rowSenderRead: TextStyle,
    val rowSubjectUnread: TextStyle,
    val rowSubjectRead: TextStyle,
    val rowPreview: TextStyle,
    val rowTime: TextStyle,
    val captionGroup: TextStyle,
    val badge: TextStyle,
    val smartPill: TextStyle,
    val overline: TextStyle,
)

fun daklyTypeExtras(fontScale: Float): DaklyTypeExtras {
    fun sp(v: Float) = (v * fontScale).sp
    fun sp(v: Int) = (v * fontScale).sp
    return DaklyTypeExtras(
        rowSenderUnread = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.SemiBold, fontSize = sp(16), lineHeight = sp(21)),
        rowSenderRead = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.Medium, fontSize = sp(16), lineHeight = sp(21)),
        rowSubjectUnread = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.SemiBold, fontSize = sp(15), lineHeight = sp(20)),
        rowSubjectRead = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.Normal, fontSize = sp(15), lineHeight = sp(20)),
        rowPreview = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.Normal, fontSize = sp(14), lineHeight = sp(19)),
        rowTime = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.Medium, fontSize = sp(13), lineHeight = sp(17)),
        captionGroup = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.Medium, fontSize = sp(12.5f), lineHeight = sp(16)),
        badge = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.SemiBold, fontSize = sp(12), lineHeight = sp(16)),
        smartPill = TextStyle(fontFamily = DaklyFontFamily, fontWeight = FontWeight.Medium, fontSize = sp(15), lineHeight = sp(20)),
        overline = TextStyle(
            fontFamily = DaklyFontFamily, fontWeight = FontWeight.Medium, fontSize = sp(12), lineHeight = sp(16),
            letterSpacing = androidx.compose.ui.unit.TextUnit(0.08f, androidx.compose.ui.unit.TextUnitType.Sp),
        ),
    )
}
