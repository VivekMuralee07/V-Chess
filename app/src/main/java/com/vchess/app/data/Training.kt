package com.vchess.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A position to set up in the game screen (board editor, "play from here"); consumed by the Play tab. */
object PendingSetup {
    var fen by mutableStateOf<String?>(null)
    var color: String = "random"
    var title: String? = null
    fun request(fen: String, color: String = "random", title: String? = null) { this.color = color; this.title = title; this.fen = fen }
    fun clear() { fen = null; title = null; color = "random" }
}

/** An endgame drill: play [fen] against full-strength Stockfish and reach [goal]. */
data class EndgameDrill(
    val id: String, val title: String, val level: String, val fen: String,
    val goal: String,            // "win" | "draw"
    val text: String,
    val tip: String,
) {
    val playerWhite: Boolean get() = fen.split(" ").getOrNull(1) != "b"
}

object Endgames {
    val drills = listOf(
        EndgameDrill("kq-k", "Queen checkmate", "Beginner", "8/8/8/4k3/8/8/8/4K2Q w - - 0 1", "win",
            "King and queen against a lone king. Push the king to the edge and mate it.",
            "Use the queen a knight's move away from the enemy king to shrink its box, then bring your king up. Watch out for stalemate!"),
        EndgameDrill("krr-k", "Two-rook ladder", "Beginner", "8/8/8/4k3/8/8/8/R3K2R w - - 0 1", "win",
            "Two rooks mate without help from the king by taking turns cutting off ranks.",
            "One rook checks, the other cuts off the next rank. Move a rook to the far side if the king attacks it."),
        EndgameDrill("kr-k", "Rook checkmate", "Beginner", "8/8/8/4k3/8/8/8/R3K3 w - - 0 1", "win",
            "King and rook against king. The rook cuts the king off; your king does the pushing.",
            "Put the kings in opposition, then check with the rook. Use waiting moves with the rook to gain the opposition."),
        EndgameDrill("kp-k-win", "Pawn endgame: king in front", "Beginner", "4k3/8/4K3/4P3/8/8/8/8 w - - 0 1", "win",
            "Your king is on the sixth rank in front of its pawn: this always wins. Promote the pawn.",
            "Keep your king in front of the pawn and push it only when the king has cleared the way (the key squares)."),
        EndgameDrill("kp-k-draw", "Opposition defence", "Intermediate", "4k3/8/8/4K3/4P3/8/8/8 b - - 0 1", "draw",
            "You are Black. Take the opposition and hold the draw against king and pawn.",
            "Answer every king move by facing the enemy king with one square between you; retreat straight back in front of the pawn."),
        EndgameDrill("lucena", "Lucena position", "Intermediate", "1K1k4/1P6/8/8/8/8/r7/2R5 w - - 0 1", "win",
            "The most important winning rook endgame. Free your king and promote by 'building a bridge'.",
            "Check the black king away with Rd1+, then put the rook on the fourth rank (Rd4) to shield your king from checks."),
        EndgameDrill("philidor", "Philidor defence", "Intermediate", "3k4/7R/r7/3PK3/8/8/8/8 b - - 0 1", "draw",
            "You are Black. Hold the draw with rook and king against rook and pawn.",
            "Keep your rook on the sixth rank until the pawn advances to it, then check from behind."),
        EndgameDrill("kbb-k", "Two-bishop mate", "Advanced", "8/8/8/4k3/8/8/8/2B1KB2 w - - 0 1", "win",
            "Two bishops side by side form a wall. Drive the king to a corner and mate.",
            "Keep the bishops next to each other on a diagonal pair and use your king to take away squares."),
        EndgameDrill("kbn-k", "Bishop and knight mate", "Expert", "8/8/8/4k3/8/8/8/2B1KN2 w - - 0 1", "win",
            "The hardest basic mate: only a corner of the bishop's colour works. You have 50 moves.",
            "Drive the king to the edge, then use the 'W manoeuvre' with the knight to push it into the right corner."),
    )
    fun byId(id: String) = drills.firstOrNull { it.id == id }

    private var sp: SharedPreferences? = null
    var done by mutableStateOf<Set<String>>(emptySet()); private set
    fun init(context: Context) {
        sp = context.getSharedPreferences("training", Context.MODE_PRIVATE)
        done = sp?.getStringSet("endgamesDone", emptySet())?.toSet() ?: emptySet()
    }
    fun markDone(id: String) { done = done + id; sp?.edit()?.putStringSet("endgamesDone", done)?.apply() }
    internal fun restore(ids: Set<String>) { done = ids; sp?.edit()?.putStringSet("endgamesDone", done)?.apply() }
}

/** One line in the player's repertoire, scheduled with a Leitner box (spaced repetition). */
@Serializable
data class RepertoireEntry(
    val key: String,             // study key ("g:..." or "c:...")
    val title: String,
    val side: String,            // White | Black: the side the player practises
    val box: Int = 0,            // 0..5
    val due: Long = 0,           // epoch day when the line is next due
    val reviews: Int = 0,
    val lapses: Int = 0,
)

object Repertoire {
    /** Days until the next review for each box. */
    val intervals = listOf(0, 1, 3, 7, 16, 35)
    private val json = Json { ignoreUnknownKeys = true }
    private var sp: SharedPreferences? = null
    var entries by mutableStateOf<List<RepertoireEntry>>(emptyList()); private set

    fun today(): Long = System.currentTimeMillis() / 86_400_000L + 0 // UTC day number

    fun init(context: Context) {
        sp = context.getSharedPreferences("training", Context.MODE_PRIVATE)
        entries = runCatching { json.decodeFromString(ListSerializer(RepertoireEntry.serializer()), sp?.getString("repertoire", "[]") ?: "[]") }.getOrDefault(emptyList())
    }

    private fun save() { sp?.edit()?.putString("repertoire", json.encodeToString(ListSerializer(RepertoireEntry.serializer()), entries))?.apply() }
    internal fun restore(list: List<RepertoireEntry>) { entries = list; save() }
    internal fun setForTests(list: List<RepertoireEntry>) { entries = list }
    fun encoded(): String = json.encodeToString(ListSerializer(RepertoireEntry.serializer()), entries)

    fun contains(key: String) = entries.any { it.key == key }
    fun get(key: String) = entries.firstOrNull { it.key == key }
    fun add(key: String, title: String, side: String) {
        if (contains(key)) return
        entries = entries + RepertoireEntry(key, title, side, 0, today()); save()
    }
    fun remove(key: String) { entries = entries.filterNot { it.key == key }; save() }
    fun setSide(key: String, side: String) { entries = entries.map { if (it.key == key) it.copy(side = side) else it }; save() }

    val due: List<RepertoireEntry> get() = entries.filter { it.due <= today() }.sortedBy { it.due }

    /** Records a practice run: a clean run moves the line up a box, a mistake sends it back to box 1. */
    fun record(key: String, mistakes: Int, now: Long = today()) {
        entries = entries.map { e ->
            if (e.key != key) e else {
                val box = if (mistakes == 0) (e.box + 1).coerceAtMost(intervals.lastIndex) else 1
                e.copy(box = box, due = now + intervals[box], reviews = e.reviews + 1, lapses = e.lapses + if (mistakes > 0) 1 else 0)
            }
        }
        save()
    }
}
