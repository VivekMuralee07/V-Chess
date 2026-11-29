package com.vchess.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.chess.formatClock
import com.vchess.app.chess.symbol
import com.vchess.app.engine.Eval
import com.vchess.app.ui.theme.VColors
import io.github.alluhemanth.chess.core.piece.PieceColor
import io.github.alluhemanth.chess.core.piece.PieceType

@Composable
fun PlayerStrip(
    name: String, color: PieceColor, clockMs: Long?, active: Boolean, captured: List<PieceType>, materialAdv: Int,
    thinking: Boolean = false, modifier: Modifier = Modifier,
) {
    val pulse = rememberInfiniteTransition(label = "p")
    val glow by pulse.animateFloat(0.3f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "g")
    val low = clockMs != null && clockMs < 20_000
    val clockBg by animateColorAsState(when {
        !active -> Color(0x22FFFFFF); low -> Color(0xFFB3261E); else -> Color(0xFFF3EEE4)
    }, label = "cb")
    val clockFg = if (active && !low) Color(0xFF15121C) else Color.White
    Row(modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp))
            .background(if (color == PieceColor.WHITE) Brush.linearGradient(listOf(Color(0xFFFFF6E0), Color(0xFFCDBB97)))
                else Brush.linearGradient(listOf(Color(0xFFB8A27E), Color(0xFF6E5B40))))
            .border(2.dp, if (active) VColors.Gold.copy(alpha = glow) else Color(0x33FFFFFF), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center) {
            PieceIcon(if (color == PieceColor.WHITE) "wK" else "bK", 32.dp)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, style = MaterialTheme.typography.titleMedium, color = VColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false))
                if (thinking) { Spacer(Modifier.width(8.dp)); ThinkingDots() }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val opp = if (color == PieceColor.WHITE) "b" else "w"
                captured.forEach { PieceIcon(opp + it.symbol(), 16.dp, Modifier.padding(end = 0.dp)) }
                if (materialAdv > 0) Text(" +$materialAdv", color = VColors.TextDim, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                if (captured.isEmpty() && materialAdv <= 0) Spacer(Modifier.height(16.dp))
            }
        }
        if (clockMs != null) {
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(clockBg)
                .then(if (active) Modifier.border(1.dp, VColors.Gold.copy(alpha = glow), RoundedCornerShape(10.dp)) else Modifier)
                .padding(horizontal = 14.dp, vertical = 8.dp)) {
                Text(formatClock(clockMs), color = clockFg, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 22.sp)
            }
        }
    }
}

@Composable
fun ThinkingDots() {
    val t = rememberInfiniteTransition(label = "dots")
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        repeat(3) { i ->
            val a by t.animateFloat(0.2f, 1f, infiniteRepeatable(tween(500, delayMillis = i * 160), RepeatMode.Reverse), label = "d$i")
            Box(Modifier.size(6.dp).clip(CircleShape).background(VColors.Teal.copy(alpha = a)))
        }
    }
}

/** Vertical evaluation bar (White at the bottom unless flipped). */
@Composable
fun EvalBar(eval: Eval?, flipped: Boolean, modifier: Modifier = Modifier, width: androidx.compose.ui.unit.Dp = 22.dp, showLabel: Boolean = true) {
    val pct by animateFloatAsState(((eval?.whiteWinPct ?: 50.0) / 100.0).toFloat(), tween(600), label = "eval")
    Box(modifier.width(width).fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(Color(0xFF2B2B2B))) {
        Canvas(Modifier.fillMaxSize()) {
            val whiteH = size.height * pct
            val top = if (!flipped) size.height - whiteH else 0f
            drawRect(Brush.horizontalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFDCD3C2))), Offset(0f, top),
                androidx.compose.ui.geometry.Size(size.width, whiteH))
            drawLine(VColors.Gold, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2f)
        }
        if (showLabel) Text(eval?.display ?: "", fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, color = if (pct > 0.5f != flipped) Color.Black else Color.White,
            modifier = Modifier.align(if ((pct > 0.5f) != flipped) Alignment.BottomCenter else Alignment.TopCenter).padding(vertical = 3.dp))
    }
}

/** Area chart of the evaluation over the game; tap/drag to jump to a move. */
@Composable
fun EvalGraph(evals: List<Eval>, current: Int, modifier: Modifier = Modifier, marks: Map<Int, Color> = emptyMap(), onSelect: (Int) -> Unit = {}) {
    Canvas(modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF15131C))
        .then(Modifier.pointerTapToIndex(evals.size, onSelect))) {
        if (evals.size < 2) return@Canvas
        val n = evals.size - 1
        fun x(i: Int) = size.width * i / n
        fun y(e: Eval) = size.height * (1f - (e.whiteWinPct / 100f).toFloat())
        val area = Path().apply {
            moveTo(0f, size.height)
            evals.forEachIndexed { i, e -> lineTo(x(i), y(e)) }
            lineTo(size.width, size.height); close()
        }
        drawRect(Color(0xFF2A2633))
        drawPath(area, Brush.verticalGradient(listOf(Color(0xFFFFFFFF), Color(0xFFCFC4AE))))
        drawLine(Color(0x88E9B949), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.5f)
        val line = Path().apply { evals.forEachIndexed { i, e -> if (i == 0) moveTo(x(i), y(e)) else lineTo(x(i), y(e)) } }
        drawPath(line, VColors.Gold, style = Stroke(2.5f))
        marks.forEach { (i, c) -> if (i in evals.indices) drawCircle(c, 5f, Offset(x(i), y(evals[i]))) }
        if (current in evals.indices) {
            drawLine(VColors.Teal, Offset(x(current), 0f), Offset(x(current), size.height), 3f)
            drawCircle(VColors.Teal, 7f, Offset(x(current), y(evals[current])))
        }
    }
}

private fun Modifier.pointerTapToIndex(count: Int, onSelect: (Int) -> Unit): Modifier =
    this.then(Modifier.pointerInputIndex(count, onSelect))
