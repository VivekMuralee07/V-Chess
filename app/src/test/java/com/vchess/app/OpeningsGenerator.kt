package com.vchess.app

import com.vchess.app.chess.ChessModel
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Regenerates app/src/main/assets/openings.tsv from the Lichess chess-openings dataset (CC0).
 * Run with OPENINGS_SRC=<dir containing a.tsv..e.tsv>. Output columns: positionKey, eco, name, plies, uci moves (space separated).
 */
class OpeningsGenerator {
    @Test fun generate() {
        val src = System.getenv("OPENINGS_SRC"); assumeTrue(src != null)
        val out = StringBuilder()
        var ok = 0; var bad = 0
        listOf("a", "b", "c", "d", "e").forEach { f ->
            File(src, "$f.tsv").readLines().drop(1).forEach { line ->
                val (eco, name, pgn) = line.split("\t")
                val sans = pgn.split(" ").filter { it.isNotBlank() && !it.endsWith(".") }
                val uci = ChessModel.sanListToUci(sans)
                if (uci == null) { bad++; return@forEach }
                val m = ChessModel(); uci.forEach { m.play(it) }
                out.append(ChessModel.positionKey(m.fen)).append('\t').append(eco).append('\t').append(name).append('\t').append(uci.size).append('\t').append(uci.joinToString(" ")).append('\n')
                ok++
            }
        }
        File("src/main/assets/openings.tsv").writeText(out.toString())
        println("OPENINGS generated=$ok failed=$bad")
    }
}
