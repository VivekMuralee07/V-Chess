package com.vchess.app.chess

import io.github.alluhemanth.chess.core.ChessGame
import io.github.alluhemanth.chess.core.board.Board
import io.github.alluhemanth.chess.core.board.File
import io.github.alluhemanth.chess.core.board.Rank
import io.github.alluhemanth.chess.core.board.Square
import io.github.alluhemanth.chess.core.game.GameResult
import io.github.alluhemanth.chess.core.game.GameState
import io.github.alluhemanth.chess.core.game.GameUtils
import io.github.alluhemanth.chess.core.move.Move
import io.github.alluhemanth.chess.core.piece.Piece
import io.github.alluhemanth.chess.core.piece.PieceColor
import io.github.alluhemanth.chess.core.piece.PieceType
import io.github.alluhemanth.chess.core.utils.FenUtils
import io.github.alluhemanth.chess.core.utils.SanUtils

const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

/** Square index helpers: index = rank * 8 + file, with a1 = 0 and h8 = 63. */
fun sqIndex(sq: Square): Int = (sq.rank.value - 1) * 8 + (sq.file.value - 'a')
fun sqOf(index: Int): Square = Square(File('a' + index % 8), Rank(index / 8 + 1))
fun sqName(index: Int): String = "${'a' + index % 8}${index / 8 + 1}"
fun sqFromName(name: String): Int = (name[1] - '1') * 8 + (name[0] - 'a')

/** Why a game ended. */
enum class EndReason(val label: String) {
    CHECKMATE("Checkmate"), STALEMATE("Stalemate"), REPETITION("Threefold repetition"),
    FIFTY_MOVES("50-move rule"), INSUFFICIENT("Insufficient material"), TIMEOUT("Time out"),
    RESIGNATION("Resignation"), AGREEMENT("Draw by agreement"), ABANDONED("Opponent left"),
    TIMEOUT_VS_INSUFFICIENT("Timeout vs insufficient material")
}

/** Outcome. winner == null means draw. */
data class Outcome(val winner: PieceColor?, val reason: EndReason) {
    val resultString: String get() = when (winner) {
        PieceColor.WHITE -> "1-0"; PieceColor.BLACK -> "0-1"; null -> "1/2-1/2"
    }
}

/** One played half-move with everything the UI, sounds and analysis need. */
data class Ply(
    val move: Move,
    val uci: String,
    val san: String,
    val fenBefore: String,
    val fenAfter: String,
    val moved: Piece,
    val captured: Piece?,
    val isCheck: Boolean,
) {
    val isCastle get() = move.isCastlingKingside || move.isCastlingQueenside
    val isPromotion get() = move.promotionPieceType != null
}

/**
 * Mutable game wrapper built on top of chess-core-kmp's immutable Board/GameState
 * primitives. Keeps its own ply history so that games starting from arbitrary FENs
 * (puzzles) can be undone and so threefold repetition is tracked correctly.
 */
class ChessModel(val startFen: String = START_FEN) {
    var board: Board; private set
    var state: GameState; private set
    private val history = mutableListOf<Ply>()
    private var legalCache: List<Move>? = null

    init {
        val (b, s) = FenUtils.parseFen(startFen)
        board = b; state = s
    }

    val plies: List<Ply> get() = history
    val sideToMove: PieceColor get() = state.currentPlayer
    val fen: String get() = FenUtils.getFenFromBoardAndState(board, state)
    val lastPly: Ply? get() = history.lastOrNull()

    fun copy(): ChessModel {
        val m = ChessModel(startFen)
        history.forEach { m.play(it.uci) }
        return m
    }

    fun pieceAt(index: Int): Piece? = board[sqOf(index)]

    /** 64-element array of pieces, a1 = 0. */
    fun pieces(): Array<Piece?> = Array(64) { board[sqOf(it)] }

    fun legalMoves(): List<Move> {
        legalCache?.let { return it }
        val moves = ChessGame(board.copy(), state).getLegalMoves()
        legalCache = moves
        return moves
    }

    fun legalTargets(from: Int): List<Move> {
        val sq = sqOf(from)
        return legalMoves().filter { it.from == sq }
    }

    fun isInCheck(): Boolean = GameUtils.isKingInCheck(state.currentPlayer, board)

    fun kingIndex(color: PieceColor): Int? =
        (0 until 64).firstOrNull { pieceAt(it)?.let { p -> p.pieceType == PieceType.KING && p.color == color } == true }

    fun findMove(uci: String): Move? {
        if (uci.length < 4) return null
        val from = Square(uci.substring(0, 2)); val to = Square(uci.substring(2, 4))
        val promo = uci.getOrNull(4)?.let {
            when (it.lowercaseChar()) { 'q' -> PieceType.QUEEN; 'r' -> PieceType.ROOK; 'b' -> PieceType.BISHOP; 'n' -> PieceType.KNIGHT; else -> null }
        }
        return legalMoves().firstOrNull { it.from == from && it.to == to && it.promotionPieceType == promo }
    }

    fun sanOf(uci: String): String? = findMove(uci)?.let { SanUtils.moveToSan(it, board, state) }

    /** Plays a UCI move (e2e4, e7e8q). Returns the recorded ply or null if illegal. */
    fun play(uci: String): Ply? {
        val move = findMove(uci) ?: return null
        return play(move)
    }

    fun play(move: Move): Ply? {
        val legal = legalMoves().firstOrNull { it == move } ?: return null
        val before = fen
        val moved = board[legal.from] ?: return null
        val captured = if (legal.isEnPassantCapture) Piece(PieceType.PAWN, moved.color.opposite()) else board[legal.to]
        val san = SanUtils.moveToSan(legal, board, state)
        val (nb, ns) = GameUtils.makeMove(board, state, legal)
        board = nb; state = ns; legalCache = null
        val ply = Ply(legal, legal.toUci(), san, before, fen, moved, captured, isInCheck())
        history.add(ply)
        return ply
    }

    fun undo(): Ply? {
        val last = history.removeLastOrNull() ?: return null
        val (b, s) = FenUtils.parseFen(last.fenBefore)
        board = b; state = s; legalCache = null
        return last
    }

    /** Natural game termination (not time / resignation). */
    fun outcome(): Outcome? {
        if (legalMoves().isEmpty()) {
            return if (isInCheck()) Outcome(state.currentPlayer.opposite(), EndReason.CHECKMATE)
            else Outcome(null, EndReason.STALEMATE)
        }
        if (GameUtils.hasInsufficientMaterial(board)) return Outcome(null, EndReason.INSUFFICIENT)
        if (state.halfMoveClock >= 100) return Outcome(null, EndReason.FIFTY_MOVES)
        val key = positionKey(fen)
        val reps = 1 + history.count { positionKey(it.fenBefore) == key }
        if (reps >= 3) return Outcome(null, EndReason.REPETITION)
        return null
    }

    /** True if [color] has mating material at all (used for timeout-vs-insufficient-material). */
    fun hasMatingMaterial(color: PieceColor): Boolean {
        val mine = board.getAllPieces().filter { it.first.color == color }.map { it.first.pieceType }
        if (mine.any { it == PieceType.PAWN || it == PieceType.QUEEN || it == PieceType.ROOK }) return true
        val minors = mine.count { it == PieceType.BISHOP || it == PieceType.KNIGHT }
        return minors >= 2
    }

    /** Material balance in pawns (positive = white ahead) and captured pieces per side. */
    fun capturedBy(color: PieceColor): List<PieceType> =
        history.filter { it.moved.color == color && it.captured != null }.map { it.captured!!.pieceType }
            .sortedByDescending { pieceValue(it) }

    fun materialDiff(): Int = board.getAllPieces().sumOf { (p, _) ->
        if (p.color == PieceColor.WHITE) pieceValue(p.pieceType) else -pieceValue(p.pieceType)
    }

    fun pgn(tags: Map<String, String>, result: String): String {
        val sb = StringBuilder()
        val allTags = LinkedHashMap<String, String>()
        allTags["Event"] = "V-Chess game"; allTags["Site"] = "V-Chess for Android"
        allTags.putAll(tags)
        allTags["Result"] = result
        if (startFen != START_FEN) { allTags["SetUp"] = "1"; allTags["FEN"] = startFen }
        allTags.forEach { (k, v) -> sb.append("[$k \"$v\"]\n") }
        sb.append('\n')
        sb.append(moveText()).append(' ').append(result)
        return sb.toString()
    }

    fun moveText(): String {
        val (_, s0) = FenUtils.parseFen(startFen)
        var moveNo = s0.fullMoveNumber
        var white = s0.currentPlayer == PieceColor.WHITE
        val sb = StringBuilder()
        history.forEachIndexed { i, p ->
            if (white) sb.append("$moveNo. ") else if (i == 0) sb.append("$moveNo... ")
            sb.append(p.san).append(' ')
            if (!white) moveNo++
            white = !white
        }
        return sb.toString().trim()
    }

    companion object {
        fun positionKey(fen: String) = fen.split(" ").take(4).joinToString(" ")
        fun pieceValue(t: PieceType) = when (t) {
            PieceType.PAWN -> 1; PieceType.KNIGHT -> 3; PieceType.BISHOP -> 3
            PieceType.ROOK -> 5; PieceType.QUEEN -> 9; PieceType.KING -> 0
        }
        fun isValidFen(fen: String): Boolean = try { FenUtils.parseFen(fen); true } catch (_: Exception) { false }

        /** Parses SAN movetext (optionally a full PGN) into UCI moves from [startFen]. */
        fun sanListToUci(sans: List<String>, startFen: String = START_FEN): List<String>? {
            val m = ChessModel(startFen)
            val out = mutableListOf<String>()
            for (san in sans) {
                val clean = san.trim().trimEnd('!', '?', '+', '#')
                val move = m.legalMoves().firstOrNull {
                    SanUtils.moveToSan(it, m.board, m.state).trimEnd('+', '#') == clean
                } ?: return null
                out += move.toUci(); m.play(move)
            }
            return out
        }
    }
}

fun PieceColor.label() = if (this == PieceColor.WHITE) "White" else "Black"
fun PieceType.symbol() = when (this) {
    PieceType.PAWN -> "P"; PieceType.KNIGHT -> "N"; PieceType.BISHOP -> "B"
    PieceType.ROOK -> "R"; PieceType.QUEEN -> "Q"; PieceType.KING -> "K"
}
fun Piece.code(): String = (if (color == PieceColor.WHITE) "w" else "b") + pieceType.symbol()
