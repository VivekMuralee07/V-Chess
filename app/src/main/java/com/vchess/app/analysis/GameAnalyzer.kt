package com.vchess.app.analysis

import com.vchess.app.chess.ChessModel
import com.vchess.app.chess.Ply
import com.vchess.app.engine.ChessEngine
import com.vchess.app.engine.Eval
import io.github.alluhemanth.chess.core.piece.PieceColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.exp

enum class MoveClass(val label: String, val symbol: String, val color: Long) {
    BRILLIANT("Brilliant", "!!", 0xFF1BADA6), GREAT("Great", "!", 0xFF5B8BD6), BEST("Best", "★", 0xFF7FB13C),
    EXCELLENT("Excellent", "👍", 0xFF97BE4F), GOOD("Good", "✓", 0xFF95B776), BOOK("Book", "📖", 0xFFA88865),
    INACCURACY("Inaccuracy", "?!", 0xFFF2C14E), MISTAKE("Mistake", "?", 0xFFE58F2A), BLUNDER("Blunder", "??", 0xFFCA3431),
    MISSED_WIN("Missed win", "✗", 0xFFDB6E2E),
}

/**
 * Rates one move from the evaluations before and after it (White's point of view), using the
 * same win-probability thresholds as the full review. Used for the live in-game rating.
 */
fun classifyMove(moverWhite: Boolean, before: Eval, after: Eval, playedBest: Boolean, plyIndex: Int): MoveClass {
    val wBefore = if (moverWhite) before.whiteWinPct else 100 - before.whiteWinPct
    val wAfter = if (moverWhite) after.whiteWinPct else 100 - after.whiteWinPct
    val loss = (wBefore - wAfter).coerceAtLeast(0.0)
    return when {
        playedBest -> if (plyIndex < 8 && loss < 2) MoveClass.BOOK else MoveClass.BEST
        wBefore > 85 && wAfter < 60 -> MoveClass.MISSED_WIN
        loss < 2 -> if (plyIndex < 8) MoveClass.BOOK else MoveClass.EXCELLENT
        loss < 6 -> MoveClass.GOOD
        loss < 12 -> MoveClass.INACCURACY
        loss < 22 -> MoveClass.MISTAKE
        else -> MoveClass.BLUNDER
    }
}

data class MoveReview(
    val ply: Ply,
    val index: Int,
    val evalBefore: Eval,
    val evalAfter: Eval,
    val bestMoveUci: String?,
    val bestMoveSan: String?,
    val bestLine: List<String>,
    val classification: MoveClass,
    val winLoss: Double,
)

data class SideSummary(val accuracy: Double, val counts: Map<MoveClass, Int>, val estimatedElo: Int)

data class GameReview(
    val moves: List<MoveReview>,
    val evals: List<Eval>,
    val white: SideSummary,
    val black: SideSummary,
)

/**
 * Engine-driven post-game review: evaluates every position, classifies each move by the
 * change in winning chances (lichess-style), and computes per-side accuracy.
 */
class GameAnalyzer(private val engine: ChessEngine) {

    /** Runs on Dispatchers.Default: replaying positions with chess-core is CPU-heavy. */
    suspend fun analyse(model: ChessModel, depth: Int = 14, onProgress: (Float) -> Unit = {}): GameReview =
        withContext(Dispatchers.Default) { analyseInternal(model, depth, onProgress) }

    private suspend fun analyseInternal(model: ChessModel, depth: Int, onProgress: (Float) -> Unit): GameReview {
        val plies = model.plies
        val fens = listOf(model.startFen.takeIf { plies.isEmpty() } ?: plies.first().fenBefore) + plies.map { it.fenAfter }
        val results = fens.mapIndexed { i, fen ->
            coroutineContext.ensureActive()
            onProgress(i / fens.size.toFloat())
            val replay = ChessModel(fen)
            if (replay.outcome() != null) {
                val o = replay.outcome()!!
                val e = when (o.winner) { PieceColor.WHITE -> Eval(mate = 1); PieceColor.BLACK -> Eval(mate = -1); null -> Eval(0) }
                Triple(e, null as String?, emptyList<String>()) to null
            } else {
                val r = engine.analyse(fen, depth, multiPv = 2, movetimeMs = 900)
                Triple(r.eval, r.bestMove, r.lines.firstOrNull()?.pv ?: emptyList()) to r.lines.getOrNull(1)?.eval
            }
        }
        onProgress(1f)
        val evals = results.map { it.first.first }
        val reviews = plies.mapIndexed { i, ply ->
            val (before, best, line) = results[i].first
            val second = results[i].second
            val after = evals[i + 1]
            val white = ply.moved.color == PieceColor.WHITE
            val wBefore = if (white) before.whiteWinPct else 100 - before.whiteWinPct
            val wAfter = if (white) after.whiteWinPct else 100 - after.whiteWinPct
            val loss = (wBefore - wAfter).coerceAtLeast(0.0)
            val isBest = best == ply.uci
            val wSecond = second?.let { if (white) it.whiteWinPct else 100 - it.whiteWinPct }
            val onlyMove = isBest && wSecond != null && wBefore - wSecond > 18
            val sacrifice = isBest && isSacrifice(ply) && wAfter > 45
            val cls = when {
                sacrifice -> MoveClass.BRILLIANT
                onlyMove -> MoveClass.GREAT
                isBest -> if (i < 8 && loss < 2) MoveClass.BOOK else MoveClass.BEST
                wBefore > 85 && wAfter < 60 -> MoveClass.MISSED_WIN
                loss < 2 -> if (i < 8) MoveClass.BOOK else MoveClass.EXCELLENT
                loss < 6 -> MoveClass.GOOD
                loss < 12 -> MoveClass.INACCURACY
                loss < 22 -> MoveClass.MISTAKE
                else -> MoveClass.BLUNDER
            }
            val bestSan = best?.let { ChessModel(ply.fenBefore).sanOf(it) }
            MoveReview(ply, i, before, after, best, bestSan, line, cls, loss)
        }
        return GameReview(reviews, evals, summary(reviews, PieceColor.WHITE), summary(reviews, PieceColor.BLACK))
    }

    /** A move that leaves material en prise: the mover gives up >= 2 pawns of value. */
    private fun isSacrifice(ply: Ply): Boolean {
        val m = ChessModel(ply.fenAfter)
        val myValue = ChessModel.pieceValue(ply.moved.pieceType)
        val gained = ply.captured?.let { ChessModel.pieceValue(it.pieceType) } ?: 0
        if (myValue - gained < 2) return false
        val dest = ply.uci.substring(2, 4)
        return m.legalMoves().any { it.to.toString() == dest }
    }

    private fun summary(reviews: List<MoveReview>, color: PieceColor): SideSummary {
        val mine = reviews.filter { it.ply.moved.color == color }
        if (mine.isEmpty()) return SideSummary(100.0, emptyMap(), 0)
        val accs = mine.map { (103.1668 * exp(-0.04354 * it.winLoss) - 3.1669).coerceIn(0.0, 100.0) }
        val acc = accs.average()
        val counts = mine.groupingBy { it.classification }.eachCount()
        val elo = (400 + (acc / 100.0).let { it * it * it } * 2600).toInt()
        return SideSummary(acc, counts, elo)
    }
}
