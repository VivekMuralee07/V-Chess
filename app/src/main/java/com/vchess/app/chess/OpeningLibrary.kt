package com.vchess.app.chess

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class OpeningTrap(val name: String, val pgn: String, val text: String)

/** A hand-written opening guide (assets/openings_explained.json). [notes] has one entry per ply of [pgn]. */
@Serializable
data class ExplainedOpening(
    val id: String,
    val name: String,
    val eco: String,
    val category: String,          // e4 | d4 | flank
    val side: String,              // White | Black: who the opening is chosen by
    val level: String,             // Beginner | Intermediate | Advanced
    val pgn: String,
    val summary: String,
    val history: String = "",
    val notes: List<String> = emptyList(),
    val whitePlans: List<String> = emptyList(),
    val blackPlans: List<String> = emptyList(),
    val structure: String = "",
    val traps: List<OpeningTrap> = emptyList(),
    val mistakes: List<String> = emptyList(),
    val keyIdeas: List<String> = emptyList(),
    val source: String? = null,
) {
    val sans: List<String> get() = pgnSans(pgn)
    val family: String get() = name.substringBefore(':').trim()
}

/** One named line from the Lichess opening dataset (CC0). */
data class CatalogLine(val index: Int, val eco: String, val name: String, val uci: List<String>) {
    val family: String get() = name.substringBefore(':').trim()
    val variation: String get() = name.substringAfter(':', "").trim()
    val category: String get() = when (uci.firstOrNull()) { "e2e4" -> "e4"; "d2d4" -> "d4"; else -> "flank" }
}

/** What the study screen shows: a sequence of book moves with optional notes and guide. */
data class StudyLine(
    val key: String,
    val title: String,
    val eco: String,
    val uci: List<String>,
    val notes: List<String>? = null,
    val guide: ExplainedOpening? = null,
    val trapText: String? = null,
    val startFen: String = START_FEN,
)

fun pgnSans(pgn: String): List<String> =
    pgn.split(Regex("""\s+""")).map { it.replace(Regex("""^\d+\.+"""), "") }
        .filter { it.isNotEmpty() && it != "*" && it !in setOf("1-0", "0-1", "1/2-1/2") }

object OpeningLibrary {
    private val json = Json { ignoreUnknownKeys = true }

    var explained by mutableStateOf<List<ExplainedOpening>>(emptyList()); private set
    var catalog by mutableStateOf<List<CatalogLine>>(emptyList()); private set
    private var prefs: android.content.SharedPreferences? = null
    var mastered by mutableStateOf<Set<String>>(emptySet()); private set

    /** Re-reads mastered lines (after restoring a backup). */
    fun reloadProgress(context: Context) {
        prefs = context.getSharedPreferences("openings_progress", Context.MODE_PRIVATE)
        mastered = prefs?.getStringSet("mastered", emptySet())?.toSet() ?: emptySet()
    }

    fun init(context: Context) {
        prefs = context.getSharedPreferences("openings_progress", Context.MODE_PRIVATE)
        mastered = prefs?.getStringSet("mastered", emptySet())?.toSet() ?: emptySet()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            explained = runCatching { parse(context.assets.open("openings_explained.json").bufferedReader().readText()) }.getOrDefault(emptyList())
        }
    }

    fun parse(text: String): List<ExplainedOpening> = json.decodeFromString(text)

    internal fun setForTests(guides: List<ExplainedOpening>, lines: List<CatalogLine>) { explained = guides; catalog = lines }
    internal fun setCatalog(lines: List<CatalogLine>) { catalog = lines }

    fun markMastered(id: String) {
        mastered = mastered + id
        prefs?.edit()?.putStringSet("mastered", mastered)?.apply()
    }

    fun guide(id: String) = explained.firstOrNull { it.id == id }

    /** The guide that explains [line]'s family, if any (e.g. any "Sicilian Defense: Najdorf..." line -> the Najdorf guide). */
    fun guideFor(name: String): ExplainedOpening? {
        val exact = explained.firstOrNull { name.startsWith(it.name) }
        if (exact != null) return exact
        val fam = name.substringBefore(':').trim()
        return explained.firstOrNull { it.family == fam }
    }

    /**
     * Route keys: "g:<id>" guide main line, "t:<id>:<n>" a guide's trap line, "c:<index>" a catalog line.
     */
    fun resolve(key: String): StudyLine? {
        val parts = key.split(':')
        return when (parts.firstOrNull()) {
            "g" -> guide(parts.getOrNull(1) ?: "")?.let { g ->
                val uci = ChessModel.sanListToUci(g.sans) ?: return null
                StudyLine(key, g.name, g.eco, uci, g.notes.takeIf { it.size == uci.size }, g)
            }
            "t" -> guide(parts.getOrNull(1) ?: "")?.let { g ->
                val t = g.traps.getOrNull(parts.getOrNull(2)?.toIntOrNull() ?: -1) ?: return null
                val uci = ChessModel.sanListToUci(pgnSans(t.pgn)) ?: return null
                StudyLine(key, t.name, g.eco, uci, null, g, t.text)
            }
            "f" -> key.removePrefix("f:").takeIf { ChessModel.isValidFen(it) }?.let { fen ->
                val name = OpeningBook.lookup(fen)?.display
                StudyLine(key, name ?: "Position analysis", "", emptyList(), null, null, null, fen)
            }
            "c" -> catalog.getOrNull(parts.getOrNull(1)?.toIntOrNull() ?: -1)?.let { l ->
                StudyLine(key, l.name, l.eco, l.uci, null, guideFor(l.name))
            }
            else -> null
        }
    }
}
