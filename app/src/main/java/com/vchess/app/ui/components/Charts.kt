package com.vchess.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.ui.theme.VColors
import kotlin.math.roundToInt

/** Chart palette (validated for the dark surface: CVD and contrast checks pass). */
object ChartColors {
    /** Categorical series, fixed order. */
    val series = listOf(Color(0xFF338CED), Color(0xFFE76624), Color(0xFF00A888))
    /** Win / draw / loss: green and red poles with a neutral grey midpoint. */
    val win = Color(0xFF0AAC23)
    val draw = Color(0xFF9C9C9C)
    val loss = Color(0xFFDC3C3D)
    val grid: Color get() = VColors.Outline
    val axisText: Color get() = VColors.TextDim
}

/** One line on the rating chart: (x = game number, y = rating) points plus per-point notes for the tooltip. */
data class RatingSeries(val label: String, val color: Color, val points: List<Pair<Int, Int>>, val notes: List<String>)

/**
 * Elo-over-time line chart. Single axis, 2 dp lines, recessive grid, end-of-line value labels,
 * and a tap/drag crosshair with a tooltip showing every series at that game.
 */
@Composable
fun RatingLineChart(series: List<RatingSeries>, modifier: Modifier = Modifier, height: Dp = 220.dp) {
    val tm = rememberTextMeasurer(cacheSize = 64)
    val reveal = remember(series) { Animatable(0f) }
    LaunchedEffect(series) { reveal.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    var hoverX by remember(series) { mutableStateOf<Int?>(null) }
    val allPts = series.flatMap { it.points }
    if (allPts.isEmpty()) return
    val minX = allPts.minOf { it.first }; val maxX = allPts.maxOf { it.first }.coerceAtLeast(minX + 1)
    val rawMin = allPts.minOf { it.second }; val rawMax = allPts.maxOf { it.second }
    val step = niceStep(((rawMax - rawMin).coerceAtLeast(40)) / 4.0)
    val minY = (kotlin.math.floor((rawMin - step * 0.3) / step) * step).toInt()
    val maxY = (kotlin.math.ceil((rawMax + step * 0.3) / step) * step).toInt()
    val labelStyle = TextStyle(color = ChartColors.axisText, fontSize = 10.sp)

    Canvas(modifier.fillMaxWidth().height(height)
        .pointerInput(series) {
            fun xToGame(px: Float): Int {
                val left = 44.dp.toPx(); val right = size.width - 40.dp.toPx()
                val t = ((px - left) / (right - left)).coerceIn(0f, 1f)
                return (minX + t * (maxX - minX)).roundToInt()
            }
            detectTapGestures { p -> hoverX = xToGame(p.x) }
        }
        .pointerInput(series) {
            fun xToGame(px: Float): Int {
                val left = 44.dp.toPx(); val right = size.width - 40.dp.toPx()
                val t = ((px - left) / (right - left)).coerceIn(0f, 1f)
                return (minX + t * (maxX - minX)).roundToInt()
            }
            detectDragGestures(onDragEnd = {}, onDrag = { change, _ -> hoverX = xToGame(change.position.x) })
        }) {
        val left = 44.dp.toPx(); val right = size.width - 40.dp.toPx()
        val top = 10.dp.toPx(); val bottom = size.height - 22.dp.toPx()
        fun x(g: Int) = left + (g - minX) / (maxX - minX).toFloat() * (right - left)
        fun y(r: Int) = bottom - (r - minY) / (maxY - minY).toFloat() * (bottom - top)

        // Recessive grid + y labels
        var v = minY
        while (v <= maxY) {
            drawLine(ChartColors.grid, Offset(left, y(v)), Offset(right, y(v)), 1.dp.toPx())
            val t = tm.measure(v.toString(), labelStyle)
            drawText(t, topLeft = Offset(left - t.size.width - 6.dp.toPx(), y(v) - t.size.height / 2f))
            v += step
        }
        // x labels: first and last game number
        listOf(minX, maxX).distinct().forEach { g ->
            val t = tm.measure("#$g", labelStyle)
            drawText(t, topLeft = Offset((x(g) - t.size.width / 2f).coerceIn(0f, size.width - t.size.width), bottom + 4.dp.toPx()))
        }

        val clipRight = left + (right - left) * reveal.value
        series.forEach { s ->
            if (s.points.isEmpty()) return@forEach
            val path = Path(); val fill = Path()
            s.points.forEachIndexed { i, (g, r) ->
                if (i == 0) { path.moveTo(x(g), y(r)); fill.moveTo(x(g), bottom); fill.lineTo(x(g), y(r)) }
                else { path.lineTo(x(g), y(r)); fill.lineTo(x(g), y(r)) }
            }
            fill.lineTo(x(s.points.last().first), bottom); fill.close()
            clipRect(right = clipRight) {
                if (series.size == 1) drawPath(fill, Brush.verticalGradient(listOf(s.color.copy(alpha = 0.35f), Color.Transparent), top, bottom))
                drawPath(path, s.color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
                if (s.points.size <= 40) s.points.forEach { (g, r) ->
                    drawCircle(VColors.Ink, 4.dp.toPx(), Offset(x(g), y(r)))
                    drawCircle(s.color, 3.dp.toPx(), Offset(x(g), y(r)))
                }
            }
            // Direct label at the line's end, only where the line reaches the right edge (no overlap
            // with other lines); series ending earlier are identified by the legend instead.
            if (reveal.value > 0.95f && s.points.last().first >= maxX - (maxX - minX) * 0.08f) {
                val (g, r) = s.points.last()
                val t = tm.measure(r.toString(), TextStyle(color = VColors.Text, fontSize = 11.sp, fontWeight = FontWeight.Bold))
                drawText(t, topLeft = Offset(x(g) + 6.dp.toPx(), y(r) - t.size.height / 2f))
            }
        }

        // Crosshair + tooltip
        hoverX?.let { hx ->
            drawLine(VColors.TextDim, Offset(x(hx), top), Offset(x(hx), bottom), 1.dp.toPx())
            val lines = series.mapNotNull { s ->
                val idx = s.points.indexOfLast { it.first <= hx }.takeIf { it >= 0 } ?: return@mapNotNull null
                val (g, r) = s.points[idx]
                drawCircle(Color.White, 6.dp.toPx(), Offset(x(g), y(r)))
                drawCircle(s.color, 4.dp.toPx(), Offset(x(g), y(r)))
                "${if (series.size > 1) s.label + ": " else ""}$r  ${s.notes.getOrElse(idx) { "" }}"
            }
            if (lines.isNotEmpty()) {
                val txt = tm.measure("Game #$hx\n" + lines.joinToString("\n"), TextStyle(color = VColors.Text, fontSize = 11.sp))
                val pad = 6.dp.toPx()
                val bx = (x(hx) + 8.dp.toPx()).let { if (it + txt.size.width + pad * 2 > size.width) x(hx) - txt.size.width - pad * 2 - 8.dp.toPx() else it }
                drawRoundRect(VColors.SurfaceHi, Offset(bx, top), Size(txt.size.width + pad * 2, txt.size.height + pad * 2), CornerRadius(8.dp.toPx()))
                drawRoundRect(VColors.Outline, Offset(bx, top), Size(txt.size.width + pad * 2, txt.size.height + pad * 2), CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx()))
                drawText(txt, topLeft = Offset(bx + pad, top + pad))
            }
        }
    }
}

private fun niceStep(raw: Double): Int {
    val candidates = listOf(10, 20, 25, 50, 100, 200, 250, 500)
    return candidates.firstOrNull { it >= raw } ?: 1000
}

/** Win/draw/loss donut with the win rate in the centre (2 dp surface gaps between segments). */
@Composable
fun ResultDonut(wins: Int, draws: Int, losses: Int, modifier: Modifier = Modifier, size: Dp = 132.dp) {
    val total = (wins + draws + losses).coerceAtLeast(1)
    val sweep = remember(wins, draws, losses) { Animatable(0f) }
    LaunchedEffect(wins, draws, losses) { sweep.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val stroke = this.size.minDimension * 0.16f
            val inset = stroke / 2
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            var start = -90f
            val gap = if (listOf(wins, draws, losses).count { it > 0 } > 1) 2.5f else 0f
            drawArc(VColors.SurfaceHi, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(stroke))
            listOf(wins to ChartColors.win, draws to ChartColors.draw, losses to ChartColors.loss).forEach { (n, c) ->
                if (n == 0) return@forEach
                val a = 360f * n / total * sweep.value
                drawArc(c, start + gap / 2, (a - gap).coerceAtLeast(0.5f), false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Butt))
                start += a
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${(wins * 100f / total).roundToInt()}%", color = VColors.Text, fontWeight = FontWeight.Black, fontSize = 24.sp)
            Text("win rate", color = VColors.TextDim, fontSize = 11.sp)
        }
    }
}

/** Legend row: swatch + label + count (text in text colours, swatch carries identity). */
@Composable
fun LegendItem(color: Color, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Spacer(Modifier.width(8.dp))
        Text(label, color = VColors.TextDim, fontSize = 13.sp)
        Spacer(Modifier.width(6.dp))
        Text(value, color = VColors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

/** One horizontal W/D/L stacked bar with a label column and the record as text. */
@Composable
fun ResultBar(label: String, wins: Int, draws: Int, losses: Int, maxTotal: Int, modifier: Modifier = Modifier) {
    val total = wins + draws + losses
    val grow = remember(wins, draws, losses, maxTotal) { Animatable(0f) }
    LaunchedEffect(wins, draws, losses, maxTotal) { grow.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    Row(modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = VColors.Text, fontSize = 12.sp, modifier = Modifier.width(96.dp), maxLines = 1)
        Canvas(Modifier.weight(1f).height(16.dp)) {
            val full = size.width * total / maxTotal.coerceAtLeast(1) * grow.value
            var xx = 0f
            val gap = 2.dp.toPx()
            val segs = listOf(wins to ChartColors.win, draws to ChartColors.draw, losses to ChartColors.loss).filter { it.first > 0 }
            segs.forEachIndexed { i, (n, c) ->
                val w = full * n / total.coerceAtLeast(1)
                val drawW = (w - if (i < segs.lastIndex) gap else 0f).coerceAtLeast(1f)
                drawRoundRect(c, Offset(xx, 0f), Size(drawW, size.height), CornerRadius(4.dp.toPx()))
                xx += w
            }
        }
        Spacer(Modifier.width(8.dp))
        Text("$wins-$draws-$losses", color = VColors.TextDim, fontSize = 12.sp, modifier = Modifier.width(56.dp))
    }
}

/** Recent results as lettered dots, oldest to newest. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FormDots(results: List<Double>, modifier: Modifier = Modifier) {
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        results.forEach { r ->
            val (c, l) = when (r) { 1.0 -> ChartColors.win to "W"; 0.5 -> ChartColors.draw to "D"; else -> ChartColors.loss to "L" }
            Box(Modifier.size(26.dp).clip(CircleShape).background(c), contentAlignment = Alignment.Center) {
                Text(l, color = Color.White, fontWeight = FontWeight.Black, fontSize = 12.sp)
            }
        }
    }
}
