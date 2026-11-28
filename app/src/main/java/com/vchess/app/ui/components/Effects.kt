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

/**
 * Slowly drifting aurora blobs + floating translucent chess pieces.
 *
 * Performance: the blobs and vignette are full-screen gradients. They are recorded once into
 * offscreen (cached) GPU layers and animated only by moving those layers, so a frame costs a
 * few texture blits instead of re-filling full-screen gradients. Repainting them every frame
 * starved the UI thread on mid-range phones and made taps on the home screen get lost.
 */
@Composable
fun AnimatedBackground(modifier: Modifier = Modifier, pieces: Boolean = true, content: @Composable BoxScope.() -> Unit) {
    val t = rememberInfiniteTransition(label = "bg")
    val phase by t.animateFloat(0f, 6.2832f, infiniteRepeatable(tween(28_000, easing = LinearEasing)), label = "phase")
    Box(modifier.fillMaxSize().background(VColors.Ink)) {
        AuroraBlob(Color(0x803D2A7A), 0.20f, 0.18f, 0.75f) { 0.55f + 0.45f * (0.5f + 0.5f * sin(phase)) }
        AuroraBlob(Color(0x60B07A1E), 0.85f, 0.45f, 0.70f) { 0.55f + 0.45f * (0.5f + 0.5f * sin(phase + 2.1f)) }
        AuroraBlob(Color(0x501EA88E), 0.30f, 0.85f, 0.80f) { 0.55f + 0.45f * (0.5f + 0.5f * sin(phase + 4.2f)) }
        if (pieces) FloatingPieces()
        // Static vignette, cached once.
        Canvas(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
            drawRect(Brush.radialGradient(listOf(Color.Transparent, Color(0xAA000000)), Offset(size.width / 2, size.height / 2), maxOf(size.width, size.height) * 0.8f))
        }
        content()
    }
}

/**
 * One gradient blob, recorded once into a cached offscreen layer that stays in place (its clip
 * edges coincide with the screen edges, so they never show). It "breathes" via layer alpha only.
 */
@Composable
private fun AuroraBlob(color: Color, cx: Float, cy: Float, radius: Float, alpha: () -> Float) {
    Canvas(Modifier.fillMaxSize().graphicsLayer {
        this.alpha = alpha()
        compositingStrategy = CompositingStrategy.Offscreen
    }) {
        val c = Offset(size.width * cx, size.height * cy); val r = size.width * radius
        drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), c, r), r, c)
    }
}

/** Ten small, faint piece sprites drifting upwards (cheap: small images, no full-screen fills). */
@Composable
private fun FloatingPieces() {
    val t = rememberInfiniteTransition(label = "float")
    val phase by t.animateFloat(0f, 6.2832f, infiniteRepeatable(tween(28_000, easing = LinearEasing)), label = "fp")
    val rise by t.animateFloat(0f, 1f, infiniteRepeatable(tween(40_000, easing = LinearEasing)), label = "rise")
    val floaters = remember {
        val r = Random(42)
        val codes = listOf("wK", "bQ", "wN", "bR", "wB", "bP", "wQ", "bN", "wR", "bK")
        List(10) { i -> Floater(codes[i], r.nextFloat(), r.nextFloat(), 0.5f + r.nextFloat() * 0.8f, r.nextFloat() * 360f, 0.04f + r.nextFloat() * 0.06f) }
    }
    val floaterTheme = PieceThemes.all[1]
    PieceSprites.version
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width; val h = size.height
        val px = (w * 0.16f).toInt().coerceAtLeast(8)
        floaters.forEach { f ->
            val sprite = PieceSprites.get(f.code, floaterTheme, shadow = false) ?: return@forEach
            val y = ((f.y - rise * f.speed * 10f) % 1f + 1f) % 1f
            val x = f.x + 0.03f * sin(phase * 2 + f.rot)
            val cx = x * w; val cy = y * h * 1.2f - h * 0.1f
            rotate(f.rot + phase * 8f, Offset(cx, cy)) {
                drawImage(sprite, dstOffset = androidx.compose.ui.unit.IntOffset((cx - px / 2f).toInt(), (cy - px / 2f).toInt()),
                    dstSize = androidx.compose.ui.unit.IntSize(px, px), alpha = 0.07f * f.scale)
            }
        }
    }
}

private data class Floater(val code: String, val x: Float, val y: Float, val scale: Float, val rot: Float, val speed: Float)

/** Frosted glass panel with a gradient hairline border. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    glow: Brush? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.96f else 1f, spring(0.5f, 600f), label = "press")
    Box(
        modifier
            // Tap detection sits OUTSIDE the press-scale: if the card shrank under the finger first,
            // touches near the edge fell outside it and Android cancelled the tap.
            .then(if (onClick != null) Modifier.clickable(interaction, null) { onClick() } else Modifier)
            .graphicsLayer { scaleX = s; scaleY = s }
            .clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x14FFFFFF))))
            .border(1.dp, glow ?: Brush.linearGradient(listOf(Color(0x55FFFFFF), Color(0x11FFFFFF), Color(0x33E9B949))), shape),
        content = content,
    )
}

/** Pill button with an animated gradient sheen. */
@Composable
fun GlowButton(text: String, modifier: Modifier = Modifier, brush: Brush = VColors.goldBrush, textColor: Color = Color(0xFF241800),
               enabled: Boolean = true, onClick: () -> Unit) {
    val t = rememberInfiniteTransition(label = "sheen")
    val x by t.animateFloat(-1f, 2f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "x")
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.95f else 1f, spring(0.5f, 700f), label = "s")
    Box(
        modifier
            .clickable(interaction, null, enabled = enabled) { onClick() }   // outside the press-scale (see GlassCard)
            .graphicsLayer { scaleX = s; scaleY = s }
            .clip(RoundedCornerShape(50)).background(if (enabled) brush else Brush.linearGradient(listOf(Color.Gray, Color.DarkGray)))
            .drawBehind {
                drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.35f), Color.Transparent),
                    start = Offset(size.width * x - size.width * 0.3f, 0f), end = Offset(size.width * x, size.height)))
            }
            .padding(horizontal = 22.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = textColor, style = androidx.compose.material3.MaterialTheme.typography.labelLarge) }
}

/**
 * Text filled with a moving gold gradient. The text is laid out once; the gradient is painted
 * over it in the draw phase (SrcIn), so the animation never re-measures or recomposes text.
 */
@Composable
fun ShimmerText(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "shimmer")
    val x = t.animateFloat(0f, 1000f, infiniteRepeatable(tween(3500, easing = LinearEasing), RepeatMode.Restart), label = "x")
    Text(text, style = style.copy(color = VColors.Gold), modifier = modifier
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val p = x.value
            drawRect(Brush.linearGradient(
                listOf(VColors.GoldDeep, VColors.Gold, Color(0xFFFFF6D8), VColors.Gold, VColors.GoldDeep),
                start = Offset(p - 500f, 0f), end = Offset(p, 120f), tileMode = TileMode.Mirror), blendMode = BlendMode.SrcIn)
        })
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
