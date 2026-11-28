package com.vchess.app.ui.board

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection

/**
 * Renders the Cburnett piece outlines with gradient "lacquered" fills, a specular rim
 * and a soft contact shadow, cached as bitmaps per (piece, size, theme).
 */
object PieceSprites {
    private val paths = HashMap<String, List<Pair<PieceLayer, Path>>>()
    private val cache = HashMap<String, ImageBitmap>()

    private fun layers(code: String) = paths.getOrPut(code) {
        PieceShapes.shapes[code]!!.map { layer ->
            val p = PathParser().parsePathString(layer.d).toPath()
            if (layer.evenOdd) p.fillType = PathFillType.EvenOdd
            layer to p
        }
    }

    fun sprite(code: String, sizePx: Int, theme: PieceTheme, shadow: Boolean = true): ImageBitmap {
        val key = "$code@$sizePx@${theme.id}@$shadow"
        return cache.getOrPut(key) {
            if (cache.size > 120) cache.clear()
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
            bmp
        }
    }
}
