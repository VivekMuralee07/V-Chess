package com.vchess.app.chess

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

data class Opening(val eco: String, val name: String) {
    val display get() = "$eco $name"
}

/**
 * Opening names from the Lichess chess-openings dataset (CC0), keyed by position, so
 * transpositions are recognised. Loaded in the background at launch.
 */
object OpeningBook {
    @Volatile private var byPosition: Map<String, Opening> = emptyMap()

    fun init(context: Context) {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val tsv = runCatching { context.assets.open("openings.tsv").bufferedReader().readText() }.getOrDefault("")
            byPosition = load(tsv)
            OpeningLibrary.setCatalog(parseLines(tsv))
        }
    }

    /** Every named line with its moves (column 5 of openings.tsv), in file order. */
    fun parseLines(tsv: String): List<CatalogLine> = tsv.lineSequence().mapNotNull { line ->
        val c = line.split('\t'); if (c.size < 5) null else CatalogLine(0, c[1], c[2], c[4].split(' ').filter { it.isNotBlank() })
    }.mapIndexed { i, l -> l.copy(index = i) }.toList()

    fun load(tsv: String): Map<String, Opening> = tsv.lineSequence().mapNotNull { line ->
        val c = line.split('\t'); if (c.size < 3) null else c[0] to Opening(c[1], c[2])
    }.toMap()

    internal fun setForTests(map: Map<String, Opening>) { byPosition = map }

    fun lookup(fen: String): Opening? = byPosition[ChessModel.positionKey(fen)]

    /** The most specific named opening reached in the game (the deepest matching position). */
    fun forGame(startFen: String, fensAfter: List<String>): Opening? {
        for (i in fensAfter.indices.reversed()) lookup(fensAfter[i])?.let { return it }
        return lookup(startFen)
    }
}
