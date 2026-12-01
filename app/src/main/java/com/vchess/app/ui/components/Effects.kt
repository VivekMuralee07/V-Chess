package com.vchess.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vchess.app.data.Prefs
import com.vchess.app.ui.board.PieceSprites
import com.vchess.app.ui.board.PieceThemes
import com.vchess.app.ui.theme.VColors
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Screen background: solid colour, or a gradient with soft glows in the Colorful theme. */
fun Modifier.screenBackground(): Modifier = this.drawBehind {
    drawRect(VColors.screenBrush)
    if (VColors.colorful) {
        drawCircle(Brush.radialGradient(listOf(Color(0x55FF4FA3), Color.Transparent), Offset(size.width * 0.1f, size.height * 0.05f), size.width * 0.8f),
            size.width * 0.8f, Offset(size.width * 0.1f, size.height * 0.05f))
        drawCircle(Brush.radialGradient(listOf(Color(0x4435D0FF), Color.Transparent), Offset(size.width * 0.95f, size.height * 0.75f), size.width * 0.9f),
            size.width * 0.9f, Offset(size.width * 0.95f, size.height * 0.75f))
    }
}

/** [pieces] is kept for call-site compatibility. */
@Composable
fun AnimatedBackground(modifier: Modifier = Modifier, @Suppress("UNUSED_PARAMETER") pieces: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    Box(modifier.fillMaxSize().screenBackground(), content = content)
}

/** Card: solid surface with a hairline outline. [glow] tints the outline (used to mark a featured card). */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    glow: Brush? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.98f else 1f, spring(0.6f, 800f), label = "press")
    Box(
        modifier
            .then(if (onClick != null) Modifier.clickable(interaction, null) { onClick() } else Modifier)
            .graphicsLayer { scaleX = s; scaleY = s }
            .clip(shape)
            .background(if (pressed) VColors.SurfaceHi else VColors.Surface)
            .border(if (glow != null) 1.5.dp else 1.dp, glow ?: Brush.linearGradient(listOf(VColors.Outline, VColors.Outline)), shape),
        content = content,
    )
}

/** Flat filled button (accent by default). Pass [brush] = VColors.neutralBrush for a secondary button. */
@Composable
fun GlowButton(text: String, modifier: Modifier = Modifier, brush: Brush = VColors.goldBrush, textColor: Color = VColors.OnAccent,
               enabled: Boolean = true, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.97f else 1f, spring(0.6f, 800f), label = "s")
    val neutral = brush == VColors.neutralBrush || brush == VColors.tealBrush
    Box(
        modifier
            .clickable(interaction, null, enabled = enabled) { onClick() }
            .graphicsLayer { scaleX = s; scaleY = s; alpha = if (enabled) 1f else 0.45f }
            .clip(RoundedCornerShape(12.dp))
            .background(brush)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (neutral && textColor == VColors.OnAccent) VColors.Text else textColor,
            style = androidx.compose.material3.MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** Title text (clean modern: plain, high-contrast). */
@Composable
fun ShimmerText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    Text(text, style = style.copy(color = VColors.Text), modifier = modifier)
}

/** Confetti rain; restarts whenever [key] changes. */
@Composable
fun Confetti(key: Any?, modifier: Modifier = Modifier) {
    if (key == null) return
    val prog = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { prog.animateTo(1f, tween(3200, easing = LinearEasing)) }
    val parts = remember(key) {
        val r = Random(key.hashCode())
        val palette = listOf(VColors.Gold, VColors.Teal, VColors.Ember, VColors.Violet, Color.White, VColors.Amber)
        List(140) { Confetto(r.nextFloat(), -r.nextFloat() * 0.5f, 0.6f + r.nextFloat() * 0.9f, r.nextFloat() * 360f,
            r.nextFloat() * 2 - 1, palette[r.nextInt(palette.size)], 0.6f + r.nextFloat()) }
    }
    if (prog.value >= 1f) return
    Canvas(modifier.fillMaxSize()) {
        val v = prog.value
        parts.forEach { c ->
            val y = (c.y + v * c.speed * 1.6f) * size.height
            val x = (c.x + 0.05f * sin(v * 12f + c.rot) + c.drift * v * 0.2f) * size.width
            rotate(c.rot + v * 720f * c.drift, Offset(x, y)) {
                drawRect(c.color.copy(alpha = (1f - v).coerceIn(0f, 1f) * 0.95f), Offset(x, y), Size(14f * c.size, 7f * c.size))
            }
        }
    }
}

private data class Confetto(val x: Float, val y: Float, val speed: Float, val rot: Float, val drift: Float, val color: Color, val size: Float)

@Composable
fun PieceIcon(code: String, size: Dp, modifier: Modifier = Modifier, themeId: String? = null) {
    val theme = PieceThemes.of(themeId ?: Prefs.settings.value.pieceTheme)
    PieceSprites.version
    val bmp = PieceSprites.get(code, theme, shadow = false)
    if (bmp != null) Image(bmp, null, modifier.size(size), filterQuality = androidx.compose.ui.graphics.FilterQuality.Medium)
    else Box(modifier.size(size))
}

/** Gentle bobbing for hero elements. */
fun Modifier.floating(phase: Float, amplitude: Float = 8f) = graphicsLayer { translationY = sin(phase) * amplitude }
