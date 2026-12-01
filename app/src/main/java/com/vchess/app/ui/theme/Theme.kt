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
import androidx.compose.ui.graphics.compositeOver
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
    val colorful: Boolean = false,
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

/** Vibrant theme: deep violet gradient background, translucent cards, multi-colour accents. */
val ColorfulPalette = Palette(
    dark = true,
    bg = Color(0xFF1A0E3A), surface = Color(0xD92A1A5C), surfaceHi = Color(0xE63A2878), outline = Color(0x80A78BFA),
    text = Color(0xFFFFFFFF), textDim = Color(0xFFCABFF5),
    accent = Color(0xFFFF4FA3), onAccent = Color(0xFFFFFFFF), accentSoft = Color(0xFF55205F),
    good = Color(0xFF3BE38B), bad = Color(0xFFFF5C6C), warn = Color(0xFFFFB547), info = Color(0xFF35D0FF),
    colorful = true,
)

/** Accent colours handed out to tiles, chips and icons in the Colorful theme. */
val Rainbow = listOf(Color(0xFFFF4FA3), Color(0xFF35D0FF), Color(0xFFFFB547), Color(0xFF3BE38B), Color(0xFFA78BFA), Color(0xFFFF7A45))

fun paletteFor(themeMode: String, systemDark: Boolean): Palette = when (themeMode) {
    "light" -> LightPalette
    "colorful" -> ColorfulPalette
    "system" -> if (systemDark) DarkPalette else LightPalette
    else -> DarkPalette
}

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

    val colorful get() = palette.colorful
    /** Per-item accent: rainbow colours in the Colorful theme, the single accent otherwise. */
    fun tint(i: Int): Color = if (palette.colorful) Rainbow[((i % Rainbow.size) + Rainbow.size) % Rainbow.size] else palette.accent

    /** Full-screen background: solid, or the violet gradient in the Colorful theme. */
    val screenBrush: Brush get() = if (palette.colorful)
        Brush.linearGradient(listOf(Color(0xFF2B0F55), Color(0xFF1A0E3A), Color(0xFF0B2A4F)), androidx.compose.ui.geometry.Offset.Zero,
            androidx.compose.ui.geometry.Offset(1200f, 2600f))
    else Brush.linearGradient(listOf(palette.bg, palette.bg))

    // Clean modern uses solid fills; the Colorful theme uses vivid gradients.
    private fun grad(a: Color, b: Color, solid: Color) = if (palette.colorful) Brush.linearGradient(listOf(a, b)) else Brush.linearGradient(listOf(solid, solid))
    val goldBrush: Brush get() = grad(Color(0xFFFF4FA3), Color(0xFFFF8A3D), palette.accent)
    val emberBrush: Brush get() = grad(Color(0xFFFF5C6C), Color(0xFFFF8A3D), palette.bad)
    val tealBrush: Brush get() = grad(Color(0xFF35D0FF), Color(0xFF5B6CFF), palette.surfaceHi)
    val violetBrush: Brush get() = grad(Color(0xFFA78BFA), Color(0xFFFF4FA3), palette.accent)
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

/** themeMode: "system" | "light" | "dark" | "colorful". */
@Composable
fun VChessTheme(themeMode: String = "dark", content: @Composable () -> Unit) {
    val chosen = paletteFor(themeMode, isSystemInDarkTheme())
    val dark = chosen.dark
    SideEffect { if (VColors.palette != chosen) VColors.palette = chosen }
    // Material surfaces (sheets, dialogs, menus) must be opaque even when the palette's cards are translucent.
    val p = chosen.copy(surface = chosen.surface.compositeOver(chosen.bg), surfaceHi = chosen.surfaceHi.compositeOver(chosen.bg))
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
