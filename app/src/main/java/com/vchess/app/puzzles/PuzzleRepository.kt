package com.vchess.app.puzzles

import android.content.Context
import android.net.Uri
import com.vchess.app.chess.ChessModel
import com.vchess.app.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/**
 * Puzzle in Lichess format: [fen] is the position BEFORE the opponent's setup move;
 * moves[0] is played automatically, then the solver must find moves[1], moves[3], ...
 */
@Serializable
data class Puzzle(val id: String, val fen: String, val moves: String, val rating: Int, val themes: String = "") {
    val moveList: List<String> get() = moves.trim().split(" ").filter { it.isNotBlank() }
    val themeList: List<String> get() = themes.split(" ").filter { it.isNotBlank() }
}

val PUZZLE_THEMES = linkedMapOf(
    "all" to "All themes", "mateIn1" to "Mate in 1", "mateIn2" to "Mate in 2", "mateIn3" to "Mate in 3",
    "fork" to "Forks", "pin" to "Pins", "skewer" to "Skewers", "sacrifice" to "Sacrifices",
    "discoveredAttack" to "Discovered attacks", "hangingPiece" to "Hanging pieces", "endgame" to "Endgames",
    "middlegame" to "Middlegame", "opening" to "Opening traps", "backRankMate" to "Back-rank mates",
    "deflection" to "Deflection", "promotion" to "Promotion", "short" to "Short", "long" to "Long",
)

object PuzzleRepository {
    private val json = Json { ignoreUnknownKeys = true }
    private var bundled: List<Puzzle> = emptyList()
    private var imported: MutableList<Puzzle> = mutableListOf()
    private lateinit var importFile: File
    private val http by lazy { OkHttpClient() }

    fun init(context: Context) {
        bundled = runCatching {
            context.assets.open("puzzles.json").bufferedReader().use {
                json.decodeFromString(ListSerializer(Puzzle.serializer()), it.readText())
            }
        }.getOrDefault(emptyList())
        importFile = File(context.filesDir, "imported_puzzles.json")
        imported = runCatching { json.decodeFromString(ListSerializer(Puzzle.serializer()), importFile.readText()) }
            .getOrDefault(emptyList()).toMutableList()
    }

    val all: List<Puzzle> get() = imported + bundled
    val importedCount get() = imported.size
    val totalCount get() = all.size

    fun next(theme: String, rating: Int, exclude: Set<String> = emptySet()): Puzzle? {
        val solved = Prefs.solvedPuzzles() + exclude
        val pool = all.filter { (theme == "all" || theme in it.themeList) && it.id !in solved }
            .ifEmpty { all.filter { theme == "all" || theme in it.themeList } }
        if (pool.isEmpty()) return null
        val near = pool.sortedBy { kotlin.math.abs(it.rating - rating) }.take(25)
        return near.random()
    }

    /** A puzzle near [rating] for timed modes (solved puzzles are allowed; [exclude] are not). */
    fun near(rating: Int, exclude: Set<String>): Puzzle? {
        val pool = all.filter { it.id !in exclude }
        if (pool.isEmpty()) return null
        return pool.sortedBy { kotlin.math.abs(it.rating - rating) }.take(12).random()
    }

    fun byId(id: String) = all.firstOrNull { it.id == id }

    /** Daily puzzle from the Lichess public API. */
    suspend fun fetchDaily(): Puzzle? = withContext(Dispatchers.IO) {
        runCatching {
            val body = http.newCall(Request.Builder().url("https://lichess.org/api/puzzle/daily").build()).execute().use { it.body!!.string() }
            parseLichessApi(body)
        }.getOrNull()
    }

    /** Fetches a fresh puzzle from Lichess (anonymous). */
    suspend fun fetchOnline(): Puzzle? = withContext(Dispatchers.IO) {
        runCatching {
            val body = http.newCall(Request.Builder().url("https://lichess.org/api/puzzle/next").build()).execute().use { it.body!!.string() }
            parseLichessApi(body)?.also { addImported(listOf(it)) }
        }.getOrNull()
    }

    private fun parseLichessApi(body: String): Puzzle? {
        val root = json.parseToJsonElement(body).jsonObject
        val game = root["game"]!!.jsonObject
        val puzzle = root["puzzle"]!!.jsonObject
        val pgn = game["pgn"]!!.jsonPrimitive.content
        val initialPly = puzzle["initialPly"]!!.jsonPrimitive.int
        val solution = puzzle["solution"]!!.jsonArray.map { it.jsonPrimitive.content }
        val sans = pgn.split(" ").filter { it.isNotBlank() && !it.endsWith(".") && !it.contains("...") }
        // Lichess: initialPly is the index of the last move played before the puzzle starts.
        val uci = ChessModel.sanListToUci(sans.take(initialPly + 1)) ?: return null
        val model = ChessModel()
        uci.dropLast(1).forEach { model.play(it) }
        val themes = puzzle["themes"]?.jsonArray?.joinToString(" ") { it.jsonPrimitive.content } ?: ""
        return Puzzle(puzzle["id"]!!.jsonPrimitive.content, model.fen, (listOf(uci.last()) + solution).joinToString(" "),
            puzzle["rating"]?.jsonPrimitive?.int ?: 1500, themes)
    }

    /**
     * Imports puzzles from a file: Lichess CSV (PuzzleId,FEN,Moves,Rating,...), a JSON list in
     * V-Chess format, or simple lines "FEN;uci uci uci" (solution starting with the solver's move).
     */
    suspend fun importFrom(context: Context, uri: Uri): Int = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return@withContext 0
        val parsed = parseText(text)
        addImported(parsed)
        parsed.size
    }

    fun parseText(text: String): List<Puzzle> {
        val t = text.trim()
        if (t.startsWith("[")) return runCatching { json.decodeFromString(ListSerializer(Puzzle.serializer()), t) }.getOrDefault(emptyList())
        val out = mutableListOf<Puzzle>()
        t.lineSequence().forEachIndexed { i, raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("PuzzleId")) return@forEachIndexed
            if (line.contains(";")) {
                val (fen, moves) = line.split(";", limit = 2)
                if (ChessModel.isValidFen(fen.trim())) {
                    // Simple format has no opponent setup move ("--"): the solver moves first.
                    out += Puzzle("imp-$i-${fen.hashCode()}", fen.trim(), "-- " + moves.trim(), 1500, "imported")
                }
            } else {
                val c = line.split(",")
                if (c.size >= 4 && ChessModel.isValidFen(c[1])) {
                    out += Puzzle(c[0], c[1], c[2], c[3].toIntOrNull() ?: 1500, c.getOrNull(7) ?: "")
                }
            }
        }
        return out
    }

    private fun addImported(list: List<Puzzle>) {
        val ids = all.map { it.id }.toHashSet()
        imported.addAll(0, list.filter { it.id !in ids })
        runCatching { importFile.writeText(json.encodeToString(ListSerializer(Puzzle.serializer()), imported)) }
    }
}
