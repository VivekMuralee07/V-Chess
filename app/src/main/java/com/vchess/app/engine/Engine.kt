package com.vchess.app.engine

import io.github.alluhemanth.chess.core.piece.PieceColor

/** Evaluation from WHITE's point of view. */
data class Eval(val cp: Int? = null, val mate: Int? = null) {
    /** Clamped centipawns, mates mapped to ±10000. */
    val score: Int get() = when {
        mate != null -> if (mate > 0) 10000 - mate * 10 else -10000 - mate * 10
        else -> (cp ?: 0).coerceIn(-9999, 9999)
    }
    val display: String get() = when {
        mate != null -> if (mate > 0) "M$mate" else "-M${-mate}"
        else -> {
            val p = (cp ?: 0) / 100.0
            (if (p > 0) "+" else "") + "%.1f".format(p)
        }
    }
    /** Win probability for White (lichess formula). */
    val whiteWinPct: Double get() {
        if (mate != null) return if (mate > 0) 100.0 else 0.0
        val c = (cp ?: 0).coerceIn(-1500, 1500)
        return 50 + 50 * (2 / (1 + Math.exp(-0.00368208 * c)) - 1)
    }
}

data class EngineLine(val eval: Eval, val pv: List<String>, val depth: Int)

data class SearchResult(val bestMove: String?, val lines: List<EngineLine>) {
    val eval: Eval get() = lines.firstOrNull()?.eval ?: Eval(0)
}

/** Remaining clock info for engine time management (ms). */
data class EngineClock(val whiteMs: Long, val blackMs: Long, val incMs: Long)

interface ChessEngine {
    val displayName: String
    val isNative: Boolean
    suspend fun bestMove(fen: String, level: Difficulty, clock: EngineClock?): SearchResult
    suspend fun analyse(fen: String, depth: Int, multiPv: Int = 1, movetimeMs: Long = 0): SearchResult
    suspend fun newGame() {}
}

/** Converts side-to-move relative score to White POV. */
internal fun povWhite(fen: String, cp: Int?, mate: Int?): Eval {
    val white = fen.split(" ").getOrNull(1) != "b"
    return if (white) Eval(cp, mate) else Eval(cp?.let { -it }, mate?.let { -it })
}

internal fun sideOf(fen: String) = if (fen.split(" ").getOrNull(1) == "b") PieceColor.BLACK else PieceColor.WHITE
