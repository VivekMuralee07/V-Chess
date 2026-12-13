package com.vchess.app.chess

/** Pure position-editing logic for the board editor: 64 piece codes ("wK", "bp"… as "wP"), a1 = 0. */
data class EditorPosition(val squares: List<String?>, val whiteToMove: Boolean = true) {
    fun put(index: Int, code: String?): EditorPosition {
        val list = squares.toMutableList()
        // Only one king per side: placing a king moves it.
        if (code == "wK" || code == "bK") list.indices.filter { list[it] == code }.forEach { list[it] = null }
        list[index] = if (list[index] == code) null else code
        return copy(squares = list)
    }

    fun toFen(): String {
        val rows = (7 downTo 0).joinToString("/") { r ->
            buildString {
                var empty = 0
                for (f in 0..7) {
                    val c = squares[r * 8 + f]
                    if (c == null) empty++ else {
                        if (empty > 0) { append(empty); empty = 0 }
                        val ch = c[1]
                        append(if (c[0] == 'w') ch.uppercaseChar() else ch.lowercaseChar())
                    }
                }
                if (empty > 0) append(empty)
            }
        }
        fun at(sq: String) = squares[sqFromName(sq)]
        val castle = buildString {
            if (at("e1") == "wK" && at("h1") == "wR") append('K')
            if (at("e1") == "wK" && at("a1") == "wR") append('Q')
            if (at("e8") == "bK" && at("h8") == "bR") append('k')
            if (at("e8") == "bK" && at("a8") == "bR") append('q')
        }.ifEmpty { "-" }
        return "$rows ${if (whiteToMove) "w" else "b"} $castle - 0 1"
    }

    /** Null when the position can be played; otherwise a short reason. */
    fun problem(): String? {
        if (squares.count { it == "wK" } != 1 || squares.count { it == "bK" } != 1) return "Each side needs exactly one king."
        if ((0..7).any { squares[it]?.get(1) == 'P' } || (56..63).any { squares[it]?.get(1) == 'P' }) return "Pawns can't stand on the first or last rank."
        if (squares.count { it == "wP" } > 8 || squares.count { it == "bP" } > 8) return "Too many pawns."
        val fen = toFen()
        if (!ChessModel.isValidFen(fen)) return "This position isn't valid."
        // The side that is not to move must not be in check.
        val other = fen.replaceFirst(if (whiteToMove) " w " else " b ", if (whiteToMove) " b " else " w ")
        val m = runCatching { ChessModel(other) }.getOrNull() ?: return "This position isn't valid."
        if (m.isInCheck()) return "The side not to move is in check."
        return null
    }

    companion object {
        val EMPTY = EditorPosition(List(64) { null })
        fun fromFen(fen: String): EditorPosition? {
            if (!ChessModel.isValidFen(fen)) return null
            val m = ChessModel(fen)
            return EditorPosition((0 until 64).map { m.pieceAt(it)?.code() }, m.sideToMove == io.github.alluhemanth.chess.core.piece.PieceColor.WHITE)
        }
        val START get() = fromFen(START_FEN)!!
    }
}
