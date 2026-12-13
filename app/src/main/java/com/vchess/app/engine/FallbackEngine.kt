package com.vchess.app.engine

import com.vchess.app.chess.ChessModel
import io.github.alluhemanth.chess.core.ChessGame
import io.github.alluhemanth.chess.core.board.Board
import io.github.alluhemanth.chess.core.game.GameState
import io.github.alluhemanth.chess.core.game.GameUtils
import io.github.alluhemanth.chess.core.move.Move
import io.github.alluhemanth.chess.core.piece.PieceColor
import io.github.alluhemanth.chess.core.piece.PieceType
import io.github.alluhemanth.chess.core.utils.FenUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.random.Random

/**
 * Small alpha-beta engine on top of chess-core-kmp, used when the native Stockfish
 * library is not available on the device ABI. Plays roughly 800-1200 strength.
 */
class FallbackEngine : ChessEngine {
    override val displayName = "V-Chess Lite"
    override val isNative = false

    private fun legal(b: Board, s: GameState): List<Move> = ChessGame(b.copy(), s).getLegalMoves()

    private val pst = intArrayOf(
        0, 0, 0, 0, 0, 0, 0, 0, 5, 10, 10, -20, -20, 10, 10, 5, 5, -5, -10, 0, 0, -10, -5, 5, 0, 0, 0, 20, 20, 0, 0, 0,
        5, 5, 10, 25, 25, 10, 5, 5, 10, 10, 20, 30, 30, 20, 10, 10, 50, 50, 50, 50, 50, 50, 50, 50, 0, 0, 0, 0, 0, 0, 0, 0,
    )
    private val center = intArrayOf(
        -50, -40, -30, -30, -30, -30, -40, -50, -40, -20, 0, 5, 5, 0, -20, -40, -30, 5, 10, 15, 15, 10, 5, -30, -30, 0, 15, 20, 20, 15, 0, -30,
        -30, 5, 15, 20, 20, 15, 5, -30, -30, 0, 10, 15, 15, 10, 0, -30, -40, -20, 0, 0, 0, 0, -20, -40, -50, -40, -30, -30, -30, -30, -40, -50,
    )

    private fun evaluate(b: Board): Int {
        var score = 0
        for ((p, sq) in b.getAllPieces()) {
            val r = sq.rank.value - 1; val f = sq.file.value - 'a'
            val idx = if (p.color == PieceColor.WHITE) r * 8 + f else (7 - r) * 8 + f
            val v = when (p.pieceType) {
                PieceType.PAWN -> 100 + pst[idx]
                PieceType.KNIGHT -> 320 + center[idx]
                PieceType.BISHOP -> 330 + center[idx] / 2
                PieceType.ROOK -> 500
                PieceType.QUEEN -> 900 + center[idx] / 4
                PieceType.KING -> 0
            }
            score += if (p.color == PieceColor.WHITE) v else -v
        }
        return score
    }

    private suspend fun negamax(b: Board, s: GameState, depth: Int, alphaIn: Int, beta: Int): Int {
        coroutineContext.ensureActive()
        val moves = legal(b, s)
        val sign = if (s.currentPlayer == PieceColor.WHITE) 1 else -1
        if (moves.isEmpty()) return if (GameUtils.isKingInCheck(s.currentPlayer, b)) -100000 - depth else 0
        if (depth == 0) return sign * evaluate(b)
        var alpha = alphaIn
        var best = Int.MIN_VALUE + 1
        for (m in order(moves, b)) {
            val (nb, ns) = GameUtils.makeMove(b, s, m)
            val v = -negamax(nb, ns, depth - 1, -beta, -alpha)
            if (v > best) best = v
            if (v > alpha) alpha = v
            if (alpha >= beta) break
        }
        return best
    }

    private fun order(moves: List<Move>, b: Board) = moves.sortedByDescending {
        val victim = b[it.to]?.pieceType?.let { t -> ChessModel.pieceValue(t) } ?: 0
        victim * 10 + (if (it.promotionPieceType != null) 50 else 0)
    }

    private suspend fun searchRoot(fen: String, depth: Int, noise: Int): SearchResult = withContext(Dispatchers.Default) {
        val (b, s) = FenUtils.parseFen(fen)
        val moves = legal(b, s)
        if (moves.isEmpty()) return@withContext SearchResult(null, emptyList())
        val scored = order(moves, b).map { m ->
            val (nb, ns) = GameUtils.makeMove(b, s, m)
            val v = -negamax(nb, ns, depth - 1, -1_000_000, 1_000_000) + if (noise > 0) Random.nextInt(-noise, noise + 1) else 0
            m to v
        }.sortedByDescending { it.second }
        val sign = if (s.currentPlayer == PieceColor.WHITE) 1 else -1
        val lines = scored.take(3).map { (m, v) ->
            val cp = sign * v
            val e = if (kotlin.math.abs(v) > 90000) Eval(mate = if (cp > 0) 1 else -1) else Eval(cp)
            EngineLine(e, listOf(m.toUci()), depth)
        }
        SearchResult(scored.first().first.toUci(), lines)
    }

    override suspend fun bestMove(fen: String, level: Difficulty, clock: EngineClock?): SearchResult {
        val depth = if (level.level <= 2) 1 else 2
        val noise = when { level.level <= 1 -> 250; level.level <= 3 -> 80; level.level <= 5 -> 25; else -> 0 }
        return searchRoot(fen, depth, noise)
    }

    override suspend fun analyse(fen: String, depth: Int, multiPv: Int, movetimeMs: Long): SearchResult =
        searchRoot(fen, 2, 0)
}

object Engines {
    private val fallback by lazy { FallbackEngine() }
    @Volatile private var smart: ChessEngine? = null

    /** Stockfish once its networks are downloaded, the built-in engine until then (decided per call). */
    fun get(context: android.content.Context): ChessEngine = smart ?: synchronized(this) {
        smart ?: object : ChessEngine {
            private val app = context.applicationContext
            private fun pick(): ChessEngine = if (StockfishBridge.available && EngineNets.isReady) StockfishEngine.get(app) else fallback
            override val displayName get() = pick().displayName
            override val isNative get() = pick().isNative
            override suspend fun bestMove(fen: String, level: Difficulty, clock: EngineClock?) = pick().bestMove(fen, level, clock)
            override suspend fun analyse(fen: String, depth: Int, multiPv: Int, movetimeMs: Long) = pick().analyse(fen, depth, multiPv, movetimeMs)
            override suspend fun newGame() = pick().newGame()
        }.also { smart = it }
    }
}
