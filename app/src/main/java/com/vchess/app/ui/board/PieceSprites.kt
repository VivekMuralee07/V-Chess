package com.vchess.app.ui.board

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Renders the Cburnett piece outlines with gradient "lacquered" fills, a specular rim
 * and a soft contact shadow.
 *
 * Sprites are rendered ONCE per (piece theme, shadow) at a fixed resolution on a
 * background thread and scaled at draw time. Rendering per display size on the UI
 * thread used to freeze the app on every screen change on slower phones.
 */
object PieceSprites {
    /** Render resolution in px; matched to the screen by [configure] (a square on a full-width board, +25%). */
    var RES = 192
        private set

    fun configure(screenWidthPx: Int) {
        RES = (screenWidthPx / 8 * 5 / 4).coerceIn(128, 320)
    }
    val CODES = listOf("wK", "wQ", "wR", "wB", "wN", "wP", "bK", "bQ", "bR", "bB", "bN", "bP")

    private val paths = ConcurrentHashMap<String, List<Pair<PieceLayer, Path>>>()
    private val cache = ConcurrentHashMap<String, ImageBitmap>()
    private val requested = ConcurrentHashMap.newKeySet<String>()
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "vchess-sprites").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }

    /** Bumped (snapshot state) whenever a sprite set finishes, so composables reading it redraw. */
    var version by mutableIntStateOf(0)
        private set

    /** Returns the sprite if ready; otherwise schedules its theme's set in the background and returns null. */
    fun get(code: String, theme: PieceTheme, shadow: Boolean = true): ImageBitmap? {
        cache["$code@${theme.id}@$shadow"]?.let { return it }
        prepare(theme, shadow)
        return null
    }

    /** Renders all 12 pieces of [theme] in the background (no-op if already done or queued). */
    fun prepare(theme: PieceTheme, shadow: Boolean = true) {
        if (!requested.add("${theme.id}@$shadow")) return
        val setKey = "${theme.id}@$shadow"
        worker.execute {
            try {
                CODES.forEach { code -> cache["$code@${theme.id}@$shadow"] = render(code, RES, theme, shadow) }
                version++
            } catch (t: Throwable) {
                requested.remove(setKey)   // allow a later retry instead of leaving the set missing forever
            }
        }
    }

    private fun layers(code: String) = paths.getOrPut(code) {
        PieceShapes.shapes[code]!!.map { layer ->
            val p = PathParser().parsePathString(layer.d).toPath()
            if (layer.evenOdd) p.fillType = PathFillType.EvenOdd
            layer to p
        }
    }

    @Volatile private var assets: android.content.res.AssetManager? = null
    /** Needed for the SVG piece sets stored in assets. */
    fun attach(context: android.content.Context) { assets = context.applicationContext.assets }

    /** Renders an SVG piece set (Chessnut, Merida, Fantasy) via AndroidSVG, with the same contact shadow. */
    private fun renderSvg(code: String, sizePx: Int, set: String, shadow: Boolean): ImageBitmap {
        val am = assets ?: error("PieceSprites.attach() not called")
        val svg = com.caverock.androidsvg.SVG.getFromAsset(am, "pieces/$set/$code.svg")
        val bmp = android.graphics.Bitmap.createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        if (shadow) {
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            paint.shader = android.graphics.RadialGradient(sizePx / 2f, sizePx * 0.89f, sizePx * 0.34f,
                intArrayOf(0x66000000, 0x00000000), null, android.graphics.Shader.TileMode.CLAMP)
            c.drawOval(sizePx * 0.17f, sizePx * 0.82f, sizePx * 0.83f, sizePx * 0.95f, paint)
        }
        svg.renderToCanvas(c, android.graphics.RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat()))
        return bmp.asImageBitmap()
    }

    /** Synchronous render (used by the background worker and by tests). */
    fun render(code: String, sizePx: Int, theme: PieceTheme, shadow: Boolean = true): ImageBitmap {
        theme.assetSet?.let { return renderSvg(code, sizePx, it, shadow) }
        run {
            val bmp = ImageBitmap(sizePx, sizePx)
            CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bmp), Size(sizePx.toFloat(), sizePx.toFloat())) {
                val s = sizePx / 45f
                if (shadow) {
                    drawOval(Brush.radialGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent),
                        center = Offset(size.width / 2, size.height * 0.89f), radius = size.width * 0.36f),
                        topLeft = Offset(size.width * 0.16f, size.height * 0.81f), size = Size(size.width * 0.68f, size.height * 0.14f))
                }
                val white = code[0] == 'w'
                val bodyBrush = if (white) Brush.verticalGradient(listOf(theme.lightTop, theme.lightBottom), 8f * s, 40f * s)
                    else Brush.verticalGradient(listOf(theme.darkTop, theme.darkBottom), 8f * s, 40f * s)
                val outline = if (white) theme.lightOutline else theme.outline
                scale(s, s, pivot = Offset.Zero) {
                    for ((layer, path) in layers(code)) {
                        when (layer.fill) {
                            Role.LIGHT -> drawPath(path, if (white) bodyBrush else Brush.verticalGradient(listOf(theme.lightTop, theme.lightBottom)))
                            Role.DARK -> drawPath(path, if (white) Brush.verticalGradient(listOf(theme.darkTop, theme.darkBottom)) else bodyBrush)
                            Role.HIGHLIGHT -> drawPath(path, theme.highlight)
                            null -> {}
                        }
                        val strokeColor = when (layer.stroke) {
                            Role.HIGHLIGHT -> theme.highlight
                            Role.LIGHT -> theme.lightTop
                            Role.DARK -> outline
                            null -> null
                        }
                        if (strokeColor != null) drawPath(path, strokeColor, style = Stroke(
                            width = layer.strokeWidth,
                            cap = if (layer.roundCap) StrokeCap.Round else StrokeCap.Butt,
                            join = if (layer.roundJoin) StrokeJoin.Round else StrokeJoin.Miter))
                    }
                    // Specular sheen on the upper-left of the silhouette.
                    if (theme.id != "flat") {
                        val body = layers(code).firstOrNull { it.first.fill != null }?.second
                        if (body != null) drawPath(body, Brush.linearGradient(
                            listOf(Color.White.copy(alpha = if (white) 0.35f else 0.22f), Color.Transparent),
                            start = Offset(8f, 6f), end = Offset(26f, 26f)))
                    }
                }
            }
            return bmp
        }
    }
}
