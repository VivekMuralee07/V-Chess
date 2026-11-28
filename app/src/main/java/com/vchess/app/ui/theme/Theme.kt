package com.vchess.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object VColors {
    val Ink = Color(0xFF0B0A10)
    val Night = Color(0xFF14121C)
    val Panel = Color(0xFF1D1A27)
    val PanelHi = Color(0xFF2A2638)
    val Gold = Color(0xFFE9B949)
    val GoldLight = Color(0xFFFFE3A0)
    val GoldDeep = Color(0xFFB07A1E)
    val Amber = Color(0xFFFF9F43)
    val Ember = Color(0xFFFF5E62)
    val Teal = Color(0xFF2EE6C5)
    val Violet = Color(0xFF8E7CFF)
    val Sky = Color(0xFF4FC3F7)
    val Text = Color(0xFFF3EEE4)
    val TextDim = Color(0xFFA9A2B5)
    val Good = Color(0xFF7FD36E)
    val Bad = Color(0xFFFF5C5C)

    val goldBrush = Brush.linearGradient(listOf(GoldLight, Gold, GoldDeep))
    val emberBrush = Brush.linearGradient(listOf(Amber, Ember))
    val tealBrush = Brush.linearGradient(listOf(Teal, Sky))
    val violetBrush = Brush.linearGradient(listOf(Violet, Color(0xFFD16BFF)))
}

private val scheme = darkColorScheme(
    primary = VColors.Gold, onPrimary = Color(0xFF261A00), secondary = VColors.Teal, tertiary = VColors.Violet,
    background = VColors.Ink, surface = VColors.Panel, surfaceVariant = VColors.PanelHi, onSurface = VColors.Text,
    onBackground = VColors.Text, onSurfaceVariant = VColors.TextDim, error = VColors.Bad,
)

val TitleFont = FontFamily.Serif

private val typography = Typography(
    displayLarge = TextStyle(fontFamily = TitleFont, fontWeight = FontWeight.Black, fontSize = 52.sp, letterSpacing = 6.sp),
    headlineMedium = TextStyle(fontFamily = TitleFont, fontWeight = FontWeight.Bold, fontSize = 26.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, letterSpacing = 0.5.sp),
)

@Composable
fun VChessTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
