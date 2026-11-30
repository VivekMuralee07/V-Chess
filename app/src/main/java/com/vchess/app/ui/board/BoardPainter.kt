package com.vchess.app.ui.board

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.sin
import kotlin.random.Random

/**
 * Procedurally renders a board texture (wood grain, marble veins or flat) into an
 * ImageBitmap ONCE per theme, at a fixed resolution, on a background thread. Boards
 * scale it to their size, so a frame costs one bitmap draw and screen changes cost nothing.
 */
object BoardPainter {
    /** Texture resolution in px; matched to the screen by [configure] so boards render at native sharpness. */
    var RES = 1024
        private set

    /** Sizes the texture to the device: one texel per screen pixel for a full-width board (max 2048). */
    fun configure(screenWidthPx: Int) {
        RES = ((screenWidthPx.coerceIn(768, 2048) + 7) / 8) * 8
    }
    private val cache = ConcurrentHashMap<String, ImageBitmap>()
    private val requested = ConcurrentHashMap.newKeySet<String>()
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "vchess-board").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }

    /** Bumped (snapshot state) whenever a texture finishes rendering. */
    var version by mutableIntStateOf(0)
        private set

    /** Returns the theme's texture if ready, else schedules it and returns null (draw flat squares meanwhile). */
    fun get(theme: BoardTheme): ImageBitmap? {
        cache[theme.id]?.let { return it }
        prepare(theme)
        return null
    }

    fun prepare(theme: BoardTheme) {
        if (!requested.add(theme.id)) return
        worker.execute {
            try { cache[theme.id] = texture(theme, RES); version++ }
            catch (t: Throwable) { requested.remove(theme.id) }   // retry on the next request
        }
    }

    /** Synchronous render (used by the background worker and by tests). */
    fun texture(theme: BoardTheme, sizePx: Int): ImageBitmap {
        run {
            val bmp = ImageBitmap(sizePx, sizePx)
            val scope = CanvasDrawScope()
            scope.draw(Density(1f), LayoutDirection.Ltr, Canvas(bmp), Size(sizePx.toFloat(), sizePx.toFloat())) {
                drawSquares(theme)
            }
            return bmp
        }
    }

    private fun DrawScope.drawSquares(theme: BoardTheme) {
        val sq = size.width / 8f
        for (r in 0 until 8) for (f in 0 until 8) {
            val light = (r + f) % 2 == 0  // r counts from the top (rank 8): a8 and h1 are light
            val base = if (light) theme.light else theme.dark
            val tl = Offset(f * sq, r * sq)
            val rnd = Random(r * 31 + f * 7 + theme.id.hashCode())
            clipRect(tl.x, tl.y, tl.x + sq, tl.y + sq) {
                // Base with subtle tonal variation per square, like individual wood inlays.
                val tone = rnd.nextFloat() * 0.08f - 0.04f
                val b2 = lerp(base, if (tone > 0) Color.White else Color.Black, kotlin.math.abs(tone))
                drawRect(Brush.linearGradient(listOf(b2, lerp(b2, Color.Black, 0.06f)), tl, tl + Offset(sq, sq)), tl, Size(sq, sq))
                if (theme.grain > 0f) drawGrain(tl, sq, base, theme.grain, rnd, horizontal = (r + f) % 2 == 0)
                if (theme.marble) drawMarble(tl, sq, rnd, light)
                when (theme.pattern) {
                    "felt" -> drawFelt(tl, sq, rnd, light)
                    "blueprint" -> drawBlueprint(tl, sq)
                    "slate" -> drawSlate(tl, sq, rnd, light)
                }
                // Bevel: light top-left edge, dark bottom-right edge.
                drawLine(Color.White.copy(alpha = 0.10f), tl, tl + Offset(sq, 0f), strokeWidth = sq * 0.02f)
                drawLine(Color.White.copy(alpha = 0.07f), tl, tl + Offset(0f, sq), strokeWidth = sq * 0.02f)
                drawLine(Color.Black.copy(alpha = 0.14f), tl + Offset(0f, sq), tl + Offset(sq, sq), strokeWidth = sq * 0.025f)
                drawLine(Color.Black.copy(alpha = 0.10f), tl + Offset(sq, 0f), tl + Offset(sq, sq), strokeWidth = sq * 0.025f)
            }
        }
        // Lacquer sheen across the whole board.
        drawRect(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.10f), Color.Transparent, Color.White.copy(alpha = 0.05f), Color.Transparent),
            Offset.Zero, Offset(size.width, size.height)))
    }

    private fun DrawScope.drawGrain(tl: Offset, sq: Float, base: Color, strength: Float, rnd: Random, horizontal: Boolean) {
        val lines = 26
        val phase = rnd.nextFloat() * 10f
        val freq = 1.5f + rnd.nextFloat() * 2f
        val amp = sq * (0.02f + rnd.nextFloat() * 0.05f)
        for (i in 0 until lines) {
            val t = (i + rnd.nextFloat() * 0.6f) / lines
            val p = Path()
            val steps = 14
            for (s in 0..steps) {
                val u = s / steps.toFloat()
                val wobble = sin((u * freq + t * 3f + phase) * 3.1416f) * amp + sin((u * 7f + i) * 1.3f) * amp * 0.25f
                val x = if (horizontal) tl.x + u * sq else tl.x + t * sq + wobble
                val y = if (horizontal) tl.y + t * sq + wobble else tl.y + u * sq
                if (s == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            val dark = rnd.nextFloat() < 0.6f
            val alpha = (0.05f + rnd.nextFloat() * 0.10f) * strength
            drawPath(p, if (dark) lerp(base, Color(0xFF2A1405), 0.6f).copy(alpha = alpha) else Color.White.copy(alpha = alpha * 0.6f),
                style = Stroke(width = sq * (0.006f + rnd.nextFloat() * 0.018f)))
        }
        // Occasional knot.
        if (rnd.nextFloat() < 0.18f) {
            val c = tl + Offset(sq * (0.2f + rnd.nextFloat() * 0.6f), sq * (0.2f + rnd.nextFloat() * 0.6f))
            for (k in 1..4) drawOval(lerp(base, Color(0xFF3A1E08), 0.5f).copy(alpha = 0.10f * strength),
                topLeft = c - Offset(sq * 0.05f * k, sq * 0.025f * k), size = Size(sq * 0.1f * k, sq * 0.05f * k), style = Stroke(sq * 0.008f))
        }
    }

    private fun DrawScope.drawMarble(tl: Offset, sq: Float, rnd: Random, light: Boolean) {
        repeat(5) {
            val p = Path()
            var x = tl.x + rnd.nextFloat() * sq; var y = tl.y
            p.moveTo(x, y)
            while (y < tl.y + sq) {
                x += (rnd.nextFloat() - 0.5f) * sq * 0.25f; y += sq * 0.08f
                p.lineTo(x, y)
            }
            drawPath(p, (if (light) Color(0xFF9AA0A8) else Color(0xFFDDE2E8)).copy(alpha = 0.18f + rnd.nextFloat() * 0.15f),
                style = Stroke(width = sq * (0.004f + rnd.nextFloat() * 0.012f)), blendMode = BlendMode.SrcOver)
        }
    }

    /** Cloth texture: thousands of tiny fibres. */
    private fun DrawScope.drawFelt(tl: Offset, sq: Float, rnd: Random, light: Boolean) {
        val n = 260
        repeat(n) {
            val p = tl + Offset(rnd.nextFloat() * sq, rnd.nextFloat() * sq)
            val len = sq * (0.01f + rnd.nextFloat() * 0.025f)
            val a = rnd.nextFloat() * 6.283f
            val c = if (rnd.nextBoolean()) Color.White.copy(alpha = if (light) 0.10f else 0.06f) else Color.Black.copy(alpha = 0.10f)
            drawLine(c, p, p + Offset(kotlin.math.cos(a) * len, kotlin.math.sin(a) * len), strokeWidth = sq * 0.006f)
        }
    }

    /** Technical drawing: fine grid plus a bold outline per square. */
    private fun DrawScope.drawBlueprint(tl: Offset, sq: Float) {
        val minor = Color.White.copy(alpha = 0.08f)
        for (i in 1 until 4) {
            val d = sq * i / 4f
            drawLine(minor, tl + Offset(d, 0f), tl + Offset(d, sq), strokeWidth = sq * 0.006f)
            drawLine(minor, tl + Offset(0f, d), tl + Offset(sq, d), strokeWidth = sq * 0.006f)
        }
        drawRect(Color.White.copy(alpha = 0.22f), tl, Size(sq, sq), style = Stroke(sq * 0.012f))
    }

    /** Stone: speckles and a faint vein. */
    private fun DrawScope.drawSlate(tl: Offset, sq: Float, rnd: Random, light: Boolean) {
        repeat(120) {
            val p = tl + Offset(rnd.nextFloat() * sq, rnd.nextFloat() * sq)
            drawCircle((if (rnd.nextBoolean()) Color.White else Color.Black).copy(alpha = 0.06f + rnd.nextFloat() * 0.06f),
                radius = sq * (0.003f + rnd.nextFloat() * 0.01f), center = p)
        }
        val path = Path(); var x = tl.x; var y = tl.y + rnd.nextFloat() * sq
        path.moveTo(x, y)
        while (x < tl.x + sq) { x += sq * 0.1f; y += (rnd.nextFloat() - 0.5f) * sq * 0.12f; path.lineTo(x, y) }
        drawPath(path, Color.White.copy(alpha = if (light) 0.12f else 0.08f), style = Stroke(sq * 0.008f))
    }
}
