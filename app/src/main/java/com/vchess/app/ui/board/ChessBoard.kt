package com.vchess.app.ui.board

import io.github.alluhemanth.chess.core.piece.PieceType

import androidx.compose.runtime.DisposableEffect

import androidx.compose.ui.semantics.Role

import androidx.compose.ui.semantics.onClick

import androidx.compose.ui.semantics.role

import androidx.compose.ui.semantics.contentDescription

import androidx.compose.ui.semantics.clearAndSetSemantics

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.chess.code
import io.github.alluhemanth.chess.core.piece.Piece
import io.github.alluhemanth.chess.core.piece.PieceColor
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.launch

data class BoardArrow(val from: Int, val to: Int, val color: Color = Color(0xCC2EE6C5))
data class SquareMark(val index: Int, val color: Color)
/** A transient event shown as a particle burst on [square]. [key] must change per event. */
data class BurstEvent(val key: Int, val square: Int, val colors: List<Color>)

private class Entity(val id: Int, var code: String, var square: Int, val spawned: Boolean = false)
private class EntityHolder { var entities: List<Entity> = emptyList(); var counter = 0 }

/** Diffs the previous piece entities against the new position so moved pieces keep identity and slide. */
private fun diff(old: List<Entity>, pieces: Array<Piece?>, initial: Boolean, nextId: () -> Int): Pair<List<Entity>, List<Entity>> {
    val remainingOld = old.toMutableList()
    val result = arrayOfNulls<Entity>(64)
    val unmatchedNew = mutableListOf<Pair<Int, String>>()
    for (s in 0 until 64) {
        val p = pieces[s] ?: continue
        val c = p.code()
        val same = remainingOld.firstOrNull { it.square == s && it.code == c }
        if (same != null) { remainingOld.remove(same); result[s] = same } else unmatchedNew += s to c
    }
    fun dist(a: Int, b: Int): Int { val dx = a % 8 - b % 8; val dy = a / 8 - b / 8; return dx * dx + dy * dy }
    for ((s, c) in unmatchedNew.toList()) {
        val cand = remainingOld.filter { it.code == c }.minByOrNull { dist(it.square, s) }
        if (cand != null) { remainingOld.remove(cand); cand.square = s; result[s] = cand; unmatchedNew.remove(s to c) }
    }
    // Promotions: a pawn of the same colour one rank away becomes the new piece.
    for ((s, c) in unmatchedNew.toList()) {
        val cand = remainingOld.filter { it.code == "${c[0]}P" && dist(it.square, s) <= 2 }.minByOrNull { dist(it.square, s) }
        if (cand != null) { remainingOld.remove(cand); cand.square = s; cand.code = c; result[s] = cand; unmatchedNew.remove(s to c) }
    }
    for ((s, c) in unmatchedNew) result[s] = Entity(nextId(), c, s, spawned = !initial)
    return result.filterNotNull() to remainingOld
}

@Composable
fun ChessBoard(
    pieces: Array<Piece?>,
    modifier: Modifier = Modifier,
    flipped: Boolean = false,
    boardTheme: BoardTheme = BoardThemes.all.first(),
    pieceTheme: PieceTheme = PieceThemes.all.first(),
    selected: Int? = null,
    legalTargets: List<Int> = emptyList(),
    lastMove: Pair<Int, Int>? = null,
    checkSquare: Int? = null,
    arrows: List<BoardArrow> = emptyList(),
    marks: List<SquareMark> = emptyList(),
    showCoords: Boolean = true,
    draggable: PieceColor? = null,
    burst: BurstEvent? = null,
    shakeKey: Int = 0,
    animMs: Int = 240,
    framed: Boolean = true,
    /** false for decorative boards: no touch handling at all, so swipes scroll the page. */
    interactive: Boolean = true,
    onSquareTap: (Int) -> Unit = {},
    onDragStart: (Int) -> Unit = {},
    onDrop: (Int, Int) -> Unit = { _, _ -> },
) {
    BoxWithConstraints(modifier.aspectRatio(1f)) {
        val total = constraints.maxWidth.toFloat()
        val frame = if (framed) total * 0.02f else 0f
        val boardPx = total - frame * 2
        val sq = boardPx / 8f
        val density = LocalDensity.current
        val shake = remember { Animatable(0f) }
        LaunchedEffect(shakeKey) {
            if (shakeKey != 0) shake.animateTo(0f, keyframes {
                durationMillis = 420; -18f at 50; 16f at 110; -12f at 180; 8f at 250; -4f at 320; 0f at 420
            })
        }
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { translationX = shake.value }
                .then(if (framed) Modifier.shadow(18.dp, RoundedCornerShape(10.dp), ambientColor = Color.Black, spotColor = Color.Black) else Modifier)
                .clip(RoundedCornerShape(if (framed) 10.dp else 4.dp))
                .background(Brush.linearGradient(boardTheme.frame))
        ) {
            if (framed) Canvas(Modifier.fillMaxSize()) { drawFrame(frame, boardTheme) }
            val boardDp = with(density) { boardPx.toDp() }
            val frameDp = with(density) { frame.toDp() }
            Box(Modifier.padding(frameDp).size(boardDp)) {
                BoardSurface(pieces, boardPx, sq, flipped, boardTheme, pieceTheme, selected, legalTargets, lastMove, checkSquare,
                    arrows, marks, showCoords, if (interactive) draggable else null, burst, animMs, interactive, onSquareTap, onDragStart, onDrop)
            }
        }
    }
}

private fun DrawScope.drawFrame(frame: Float, theme: BoardTheme) {
    // Raised wooden frame with bevels and an inner groove.
    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.18f), Color.Transparent, Color.Black.copy(alpha = 0.3f))))
    val rnd = Random(theme.id.hashCode())
    repeat(40) {
        val y = rnd.nextFloat() * size.height
        drawLine(Color.Black.copy(alpha = 0.06f + rnd.nextFloat() * 0.06f), Offset(0f, y), Offset(size.width, y + rnd.nextFloat() * 6f - 3f),
            strokeWidth = 1f + rnd.nextFloat() * 2f)
    }
    drawRect(Color.Black.copy(alpha = 0.45f), topLeft = Offset(frame - 3f, frame - 3f),
        size = Size(size.width - 2 * frame + 6f, size.height - 2 * frame + 6f), style = Stroke(3f))
    drawRect(Color(0x55FFE3A0), topLeft = Offset(frame * 0.35f, frame * 0.35f),
        size = Size(size.width - frame * 0.7f, size.height - frame * 0.7f), style = Stroke(1.2f))
}

@Composable
private fun BoardSurface(
    pieces: Array<Piece?>, boardPx: Float, sq: Float, flipped: Boolean, boardTheme: BoardTheme, pieceTheme: PieceTheme,
    selected: Int?, legalTargets: List<Int>, lastMove: Pair<Int, Int>?, checkSquare: Int?, arrows: List<BoardArrow>,
    marks: List<SquareMark>, showCoords: Boolean, draggable: PieceColor?, burst: BurstEvent?, animMs: Int,
    interactive: Boolean, onSquareTap: (Int) -> Unit, onDragStart: (Int) -> Unit, onDrop: (Int, Int) -> Unit,
) {
    // Shared, pre-rendered assets (rendered once per theme off the UI thread; null until ready).
    BoardPainter.version; PieceSprites.version
    val texture = BoardPainter.get(boardTheme)
    val boardSizeInt = IntSize(boardPx.roundToInt().coerceAtLeast(1), boardPx.roundToInt().coerceAtLeast(1))
    fun topLeft(index: Int): Offset {
        val f = index % 8; val r = index / 8
        return if (!flipped) Offset(f * sq, (7 - r) * sq) else Offset((7 - f) * sq, r * sq)
    }
    fun squareAt(p: Offset): Int? {
        val f = (p.x / sq).toInt(); val rTop = (p.y / sq).toInt()
        if (f !in 0..7 || rTop !in 0..7 || p.x < 0 || p.y < 0) return null
        return if (!flipped) (7 - rTop) * 8 + f else rTop * 8 + (7 - f)
    }

    // ---- piece identity tracking (pure, recomputed only when the position changes) ----
    val holder = remember { EntityHolder() }
    val piecesKey = pieces.joinToString("") { it?.code() ?: "--" }
    val (entities, ghosts) = remember(piecesKey) {
        val initial = holder.entities.isEmpty()
        val r = diff(holder.entities, pieces, initial) { ++holder.counter }
        holder.entities = r.first
        if (initial) r.first to emptyList() else r
    }

    var dragFrom by remember { mutableStateOf<Int?>(null) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }
    val currentPieces by rememberUpdatedState(pieces)
    val currentDraggable by rememberUpdatedState(draggable)
    val tap by rememberUpdatedState(onSquareTap)
    val dStart by rememberUpdatedState(onDragStart)
    val drop by rememberUpdatedState(onDrop)

    // Only animate while something actually pulses; an idle board must not redraw every frame.
    val needsPulse = selected != null || checkSquare != null || legalTargets.isNotEmpty()
    val pulseState: State<Float> = if (needsPulse) {
        val pulse = rememberInfiniteTransition(label = "pulse")
        pulse.animateFloat(0.55f, 1f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse), label = "pa")
    } else remember { mutableFloatStateOf(1f) }
    // 16 coordinate labels are redrawn every frame (pulse animation): keep them all cached.
    val textMeasurer = rememberTextMeasurer(cacheSize = 32)

    // ---- user annotations: long-press then drag = arrow, long-press release = square highlight ----
    var userArrows by remember { mutableStateOf<List<Pair<Int, Int>>>(emptyList()) }
    var userMarks by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var annotating by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(piecesKey) { userArrows = emptyList(); userMarks = emptySet() }
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current

    // One gesture handler: tap = select/move, drag = move a piece (only if one can be dragged, otherwise the
    // gesture is left to the parent so pages still scroll), long-press = annotate. Decorative boards get none.
    val gestureModifier = if (!interactive) Modifier else Modifier.pointerInput(flipped, sq) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = squareAt(down.position) ?: return@awaitEachGesture
            val piece = currentPieces[start]
            val canDrag = piece != null && piece.color == currentDraggable
            var pos = down.position
            val outcome = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull "cancel"
                    if (!ch.pressed) return@withTimeoutOrNull "up"
                    if ((ch.position - down.position).getDistance() > viewConfiguration.touchSlop) { pos = ch.position; return@withTimeoutOrNull "drag" }
                }
                @Suppress("UNREACHABLE_CODE") "cancel"
            }
            when (outcome) {
                "up" -> {
                    if (userArrows.isNotEmpty() || userMarks.isNotEmpty()) { userArrows = emptyList(); userMarks = emptySet() }
                    tap(start)
                }
                "drag" -> if (canDrag) {
                    dragFrom = start; dragPos = pos; dStart(start)
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        ch.consume(); dragPos = ch.position
                    }
                    val to = squareAt(dragPos)
                    dragFrom = null
                    if (to != null && to != start) drop(start, to)
                }
                null -> {   // long press: annotate
                    haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    annotating = start to start
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) break
                        ch.consume()
                        squareAt(ch.position)?.let { annotating = start to it }
                    }
                    val (a0, b0) = annotating ?: (start to start)
                    annotating = null
                    if (a0 == b0) userMarks = if (a0 in userMarks) userMarks - a0 else userMarks + a0
                    else { val arrow = a0 to b0; userArrows = if (arrow in userArrows) userArrows - arrow else userArrows + arrow }
                }
            }
        }
    }
    Box(
        Modifier.fillMaxSize().then(gestureModifier)
    ) {
        // Board texture + square highlights
        Canvas(Modifier.fillMaxSize()) {
            val pulseA = pulseState.value
            if (texture != null) drawImage(texture, dstSize = boardSizeInt, filterQuality = FilterQuality.High)
            else for (i in 0 until 64) {
                val light = (i % 8 + i / 8) % 2 == 1
                drawRect(if (light) boardTheme.light else boardTheme.dark, topLeft(i), Size(sq, sq))
            }
            lastMove?.let { (a, b) ->
                listOf(a, b).forEach { drawRect(Color(0x66F6E05E), topLeft(it), Size(sq, sq)) }
            }
            marks.forEach { drawRect(it.color, topLeft(it.index), Size(sq, sq)) }
            userMarks.forEach { drawRect(Color(0x99E8553E), topLeft(it), Size(sq, sq)) }
            selected?.let {
                val tl = topLeft(it)
                drawRect(Color(0x7718D6B0), tl, Size(sq, sq))
                drawRect(Color(0xFF2EE6C5).copy(alpha = pulseA), tl + Offset(2f, 2f), Size(sq - 4f, sq - 4f), style = Stroke(sq * 0.045f))
            }
            checkSquare?.let {
                val c = topLeft(it) + Offset(sq / 2, sq / 2)
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFF2D2D).copy(alpha = 0.95f * pulseA), Color(0x88FF2D2D), Color.Transparent),
                    center = c, radius = sq * 0.75f), radius = sq * 0.75f, center = c)
            }
            if (showCoords) drawCoords(sq, flipped, boardTheme, textMeasurer)
            // Legal move indicators
            legalTargets.forEach { t ->
                val c = topLeft(t) + Offset(sq / 2, sq / 2)
                if (currentPieces[t] != null) {
                    drawCircle(Color(0xAA101010), radius = sq * 0.46f, center = c, style = Stroke(sq * 0.08f))
                    drawCircle(Color(0xFF2EE6C5).copy(alpha = 0.8f), radius = sq * 0.46f, center = c, style = Stroke(sq * 0.04f))
                } else {
                    drawCircle(Color.Black.copy(alpha = 0.28f), radius = sq * 0.17f * (0.9f + 0.1f * pulseA), center = c + Offset(0f, sq * 0.02f))
                    drawCircle(Color(0xFF2EE6C5).copy(alpha = 0.55f + 0.3f * pulseA), radius = sq * 0.15f, center = c)
                }
            }
            if (dragFrom != null) squareAt(dragPos)?.let {
                drawRect(Color.White.copy(alpha = 0.35f), topLeft(it), Size(sq, sq), style = Stroke(sq * 0.06f))
            }
        }

        // Captured pieces fade and shrink
        ghosts.forEach { g ->
            key("g${g.id}") {
                val a = remember { Animatable(1f) }
                LaunchedEffect(Unit) { a.animateTo(0f, tween(animMs + 160)) }
                val tl = topLeft(g.square)
                val bmp = PieceSprites.get(g.code, pieceTheme)
                if (bmp != null) Image(bmp, null, filterQuality = FilterQuality.High, modifier =
                    Modifier.offset { IntOffset(tl.x.roundToInt(), tl.y.roundToInt()) }.size(with(LocalDensity.current) { sq.toDp() })
                        .graphicsLayer { alpha = a.value; scaleX = 0.6f + 0.4f * a.value; scaleY = 0.6f + 0.4f * a.value; rotationZ = (1 - a.value) * 25f })
            }
        }

        // Pieces
        entities.forEach { e ->
            key(e.id) {
                val target = topLeft(e.square)
                val dragging = dragFrom == e.square
                val pos = remember { Animatable(target, Offset.VectorConverter) }
                val appear = remember { Animatable(if (e.spawned) 0f else 1f) }
                val lift = remember { Animatable(1f) }
                LaunchedEffect(Unit) { if (appear.value < 1f) appear.animateTo(1f, spring(0.55f, 400f)) }
                LaunchedEffect(target, dragging) {
                    if (!dragging && pos.value != target) {
                        val d = (pos.value - target).getDistance() / sq
                        val dur = (animMs * (0.7f + 0.15f * sqrt(d))).toInt().coerceAtMost(animMs * 2)
                        kotlinx.coroutines.coroutineScope {
                            launch { lift.animateTo(1.14f, tween(dur / 2)); lift.animateTo(1f, tween(dur / 2)) }
                            pos.animateTo(target, tween(dur, easing = FastOutSlowInEasing))
                        }
                    }
                }
                LaunchedEffect(dragging, dragPos) {
                    if (dragging) pos.snapTo(dragPos - Offset(sq / 2, sq * 0.75f))
                }
                val scale = (if (dragging) 1.28f else lift.value) * appear.value
                val bmp = PieceSprites.get(e.code, pieceTheme)
                if (bmp != null) Image(bmp, null, filterQuality = FilterQuality.High, modifier =
                    Modifier.offset { IntOffset(pos.value.x.roundToInt(), pos.value.y.roundToInt()) }
                        .size(with(LocalDensity.current) { sq.toDp() })
                        .graphicsLayer {
                            scaleX = scale; scaleY = scale; alpha = appear.value
                            shadowElevation = if (dragging || lift.value > 1.01f) 10f else 0f
                        })
            }
        }

        // Arrows above pieces
        val liveArrow = annotating?.takeIf { it.first != it.second }
        if (arrows.isNotEmpty() || userArrows.isNotEmpty() || liveArrow != null) Canvas(Modifier.fillMaxSize()) {
            arrows.forEach { a -> drawArrow(topLeft(a.from) + Offset(sq / 2, sq / 2), topLeft(a.to) + Offset(sq / 2, sq / 2), sq, a.color) }
            (userArrows + listOfNotNull(liveArrow)).forEach { (f, t) ->
                drawArrow(topLeft(f) + Offset(sq / 2, sq / 2), topLeft(t) + Offset(sq / 2, sq / 2), sq, Color(0xCCF08A24))
            }
        }

        burst?.let { b -> key(b.key) { Burst(topLeft(b.square) + Offset(sq / 2, sq / 2), sq, b.colors) } }

        // Screen readers: one focusable node per square ("e4, white knight, legal move") that taps the square.
        if (rememberScreenReaderOn()) {
            val density = LocalDensity.current
            val sqDp = with(density) { sq.toDp() }
            for (i in 0 until 64) {
                val tl = topLeft(i)
                val desc = squareDescription(i, pieces[i], i == selected, i in legalTargets, lastMove, i == checkSquare)
                Box(Modifier.offset(with(density) { tl.x.toDp() }, with(density) { tl.y.toDp() }).size(sqDp)
                    .clearAndSetSemantics {
                        contentDescription = desc
                        if (interactive) { role = Role.Button; onClick(label = "Select") { tap(i); true } }
                    })
            }
        }
    }
}

private val pieceNames = mapOf(PieceType.KING to "king", PieceType.QUEEN to "queen", PieceType.ROOK to "rook",
    PieceType.BISHOP to "bishop", PieceType.KNIGHT to "knight", PieceType.PAWN to "pawn")

/** Spoken description of a square for TalkBack. */
internal fun squareDescription(i: Int, p: Piece?, selected: Boolean, legal: Boolean, lastMove: Pair<Int, Int>?, check: Boolean): String = buildString {
    append(('a' + i % 8)); append(i / 8 + 1); append(", ")
    append(p?.let { (if (it.color == PieceColor.WHITE) "white " else "black ") + pieceNames[it.pieceType] } ?: "empty")
    if (selected) append(", selected")
    if (legal) append(if (p != null) ", can capture" else ", legal move")
    if (check) append(", in check")
    if (lastMove != null && (i == lastMove.first || i == lastMove.second)) append(", last move")
}

/** True while TalkBack (or another touch-exploration service) is on; updates live. */
@Composable
private fun rememberScreenReaderOn(): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    val am = remember { context.getSystemService(android.content.Context.ACCESSIBILITY_SERVICE) as? android.view.accessibility.AccessibilityManager }
    var on by remember { mutableStateOf(am?.isTouchExplorationEnabled == true || BoardA11y.forceOn) }
    DisposableEffect(am) {
        val l = android.view.accessibility.AccessibilityManager.TouchExplorationStateChangeListener { on = it || BoardA11y.forceOn }
        am?.addTouchExplorationStateChangeListener(l)
        onDispose { am?.removeTouchExplorationStateChangeListener(l) }
    }
    return on
}

/** Test hook: render the screen-reader overlay without TalkBack. */
object BoardA11y { @Volatile var forceOn = false }

private fun DrawScope.drawCoords(sq: Float, flipped: Boolean, theme: BoardTheme, tm: androidx.compose.ui.text.TextMeasurer) {
    val style = TextStyle(fontSize = (sq / 4.4f / density / fontScale).sp, fontWeight = FontWeight.ExtraBold)
    for (i in 0 until 8) {
        val file = if (!flipped) 'a' + i else 'h' - i
        val fileLightSq = (i % 2 == 0) == flipped
        drawText(tm, file.toString(), Offset(i * sq + sq * 0.78f, 8 * sq - sq * 0.30f),
            style.copy(color = (if (fileLightSq) theme.coordLight else theme.coordDark).copy(alpha = 1f)))
        val rank = if (!flipped) 8 - i else i + 1
        val rankLightSq = (i % 2 == 0) != flipped
        drawText(tm, rank.toString(), Offset(sq * 0.05f, i * sq + sq * 0.02f),
            style.copy(color = (if (rankLightSq) theme.coordLight else theme.coordDark).copy(alpha = 1f)))
    }
}

private fun DrawScope.drawArrow(from: Offset, to: Offset, sq: Float, color: Color) {
    val ang = atan2(to.y - from.y, to.x - from.x)
    val head = sq * 0.42f
    val end = to - Offset(cos(ang) * head * 0.8f, sin(ang) * head * 0.8f)
    drawLine(color, from, end, strokeWidth = sq * 0.17f, cap = StrokeCap.Round)
    val p = Path().apply {
        moveTo(to.x, to.y)
        lineTo(to.x - cos(ang - 0.5f) * head, to.y - sin(ang - 0.5f) * head)
        lineTo(to.x - cos(ang + 0.5f) * head, to.y - sin(ang + 0.5f) * head)
        close()
    }
    drawPath(p, color)
}

@Composable
private fun Burst(center: Offset, sq: Float, colors: List<Color>) {
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(750, easing = LinearEasing)) }
    val parts = remember {
        val r = Random(System.nanoTime())
        List(26) { Triple(r.nextFloat() * 6.283f, 0.5f + r.nextFloat(), colors[r.nextInt(colors.size)]) }
    }
    if (t.value < 1f) Canvas(Modifier.fillMaxSize()) {
        val v = t.value
        drawCircle(Color.White.copy(alpha = (1 - v) * 0.5f), radius = sq * (0.3f + v * 0.9f), center = center, style = Stroke(sq * 0.06f * (1 - v)))
        parts.forEach { (a, sp, c) ->
            val d = sq * 1.3f * sp * v
            val p = center + Offset(cos(a) * d, sin(a) * d + v * v * sq * 0.8f)
            rotate(a * 57f + v * 360f, p) {
                drawRect(c.copy(alpha = 1 - v), p - Offset(sq * 0.05f, sq * 0.02f), Size(sq * 0.1f * sp, sq * 0.045f))
            }
        }
    }
}
