package com.vchess.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * "Clean modern" design system: neutral solid surfaces, one accent colour, crisp sans-serif type.
 * Colours live in a snapshot state so the whole app re-themes instantly (light / dark / system).
 */
data class Palette(
    val dark: Boolean,
    val bg: Color,          // screen background
    val surface: Color,     // cards
    val surfaceHi: Color,   // raised / selected surfaces, chips
    val outline: Color,     // hairlines
    val text: Color,
    val textDim: Color,
    val accent: Color,      // the one accent colour
    val onAccent: Color,    // text on the accent
    val accentSoft: Color,  // tinted accent background
    val good: Color,
    val bad: Color,
    val warn: Color,
    val info: Color,
)

val DarkPalette = Palette(
    dark = true,
    bg = Color(0xFF0F1115), surface = Color(0xFF171A21), surfaceHi = Color(0xFF222630), outline = Color(0xFF2C313C),
    text = Color(0xFFECEEF2), textDim = Color(0xFF9AA1AD),
    accent = Color(0xFF4C8DFF), onAccent = Color(0xFFFFFFFF), accentSoft = Color(0xFF1B2A47),
    good = Color(0xFF2FBF71), bad = Color(0xFFEF5350), warn = Color(0xFFF2A93B), info = Color(0xFF38BDF8),
)

val LightPalette = Palette(
    dark = false,
    bg = Color(0xFFF5F6F8), surface = Color(0xFFFFFFFF), surfaceHi = Color(0xFFEEF1F5), outline = Color(0xFFDDE1E8),
    text = Color(0xFF12151B), textDim = Color(0xFF5B6472),
    accent = Color(0xFF2F6BFF), onAccent = Color(0xFFFFFFFF), accentSoft = Color(0xFFE3ECFF),
    good = Color(0xFF16A35A), bad = Color(0xFFD93A3A), warn = Color(0xFFC77700), info = Color(0xFF0284C7),
)

/**
 * Semantic colours. Older call sites use the historic names (Gold, Teal, Ink...), which now map to
 * the clean-modern roles: Gold = accent, Ink = background, Panel = surface, and so on.
 */
object VColors {
    var palette by mutableStateOf(DarkPalette)

    val Bg get() = palette.bg
    val Surface get() = palette.surface
    val SurfaceHi get() = palette.surfaceHi
    val Outline get() = palette.outline
    val Accent get() = palette.accent
    val OnAccent get() = palette.onAccent
    val AccentSoft get() = palette.accentSoft

    // Historic names
    val Ink get() = palette.bg
    val Night get() = palette.surface
    val Panel get() = palette.surface
    val PanelHi get() = palette.surfaceHi
    val Gold get() = palette.accent
    val GoldLight get() = palette.accentSoft
    val GoldDeep get() = palette.accent
    val Amber get() = palette.warn
    val Ember get() = palette.bad
    val Teal get() = palette.info
    val Violet get() = palette.accent
    val Sky get() = palette.info
    val Text get() = palette.text
    val TextDim get() = palette.textDim
    val Good get() = palette.good
    val Bad get() = palette.bad

    // Solid fills (clean modern: no gradients); kept as brushes for existing call sites.
    val goldBrush: Brush get() = Brush.linearGradient(listOf(palette.accent, palette.accent))
    val emberBrush: Brush get() = Brush.linearGradient(listOf(palette.bad, palette.bad))
    val tealBrush: Brush get() = Brush.linearGradient(listOf(palette.surfaceHi, palette.surfaceHi))
    val violetBrush: Brush get() = Brush.linearGradient(listOf(palette.accent, palette.accent))
    val neutralBrush: Brush get() = Brush.linearGradient(listOf(palette.surfaceHi, palette.surfaceHi))
}

val TitleFont: FontFamily = FontFamily.Default

private val typography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 34.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 24.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 19.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
)

/** themeMode: "system" | "light" | "dark". */
@Composable
fun VChessTheme(themeMode: String = "dark", content: @Composable () -> Unit) {
    val dark = when (themeMode) { "light" -> false; "system" -> isSystemInDarkTheme(); else -> true }
    val p = if (dark) DarkPalette else LightPalette
    SideEffect { if (VColors.palette != p) VColors.palette = p }
    val scheme = if (dark) darkColorScheme(
        primary = p.accent, onPrimary = p.onAccent, secondary = p.info, tertiary = p.accent,
        background = p.bg, surface = p.surface, surfaceVariant = p.surfaceHi, onSurface = p.text,
        onBackground = p.text, onSurfaceVariant = p.textDim, outline = p.outline, error = p.bad,
        surfaceContainer = p.surface, surfaceContainerHigh = p.surfaceHi, surfaceContainerLow = p.surface,
    ) else lightColorScheme(
        primary = p.accent, onPrimary = p.onAccent, secondary = p.info, tertiary = p.accent,
        background = p.bg, surface = p.surface, surfaceVariant = p.surfaceHi, onSurface = p.text,
        onBackground = p.text, onSurfaceVariant = p.textDim, outline = p.outline, error = p.bad,
        surfaceContainer = p.surface, surfaceContainerHigh = p.surfaceHi, surfaceContainerLow = p.surface,
    )
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
