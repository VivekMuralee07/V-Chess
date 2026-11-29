package com.vchess.app.data

import android.content.Context
import com.vchess.app.chess.GameFormat
import com.vchess.app.chess.TimeControl
import com.vchess.app.engine.Difficulty
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.pow
import kotlin.math.roundToInt

/** One rated game against the computer. [score] is 1 for a win, 0.5 draw, 0 loss. */
@Serializable
data class RatedGame(
    val gameId: Long,
    val date: Long,
    val level: Int,
    val format: String,          // GameFormat.name
    val score: Double,
    val playerWhite: Boolean,
    val plies: Int,
    val botElo: Int,
    val ratingBefore: Int,
    val ratingAfter: Int,
    val reason: String,
) {
    val delta: Int get() = ratingAfter - ratingBefore
    val gameFormat: GameFormat get() = runCatching { GameFormat.valueOf(format) }.getOrDefault(GameFormat.UNLIMITED)
    val isWin get() = score == 1.0
    val isDraw get() = score == 0.5
    val isLoss get() = score == 0.0
}

/**
 * The player's Elo ratings, one per (difficulty level, game format), kept as a chronological
 * ledger of rated games. Standard Elo against the level's nominal strength, with a larger
 * K-factor while a rating is provisional.
 */
object Ratings {
    const val START = 1200
    private val json = Json { ignoreUnknownKeys = true }
    private var file: File? = null
    private val _games = MutableStateFlow<List<RatedGame>>(emptyList())
    /** Chronological (oldest first). */
    val games: StateFlow<List<RatedGame>> = _games

    fun init(context: Context) {
        val f = File(context.filesDir, "rated_games.json")
        file = f
        _games.value = if (f.exists()) runCatching {
            json.decodeFromString(ListSerializer(RatedGame.serializer()), f.readText())
        }.getOrDefault(emptyList()) else backfill(SavedGames.games.value).also { persist(it) }
    }

    fun rating(level: Int, format: GameFormat): Int = ratingIn(_games.value, level, format)
    fun gamesIn(level: Int, format: GameFormat): Int = _games.value.count { it.level == level && it.format == format.name }

    fun kFactor(gamesPlayed: Int) = when { gamesPlayed < 10 -> 40; gamesPlayed < 30 -> 24; else -> 16 }
    fun expected(rating: Int, opponent: Int) = 1.0 / (1.0 + 10.0.pow((opponent - rating) / 400.0))

    /** Rates a finished game, appends it to the ledger and returns it (with the rating change). */
    fun record(gameId: Long, date: Long, level: Int, format: GameFormat, score: Double, playerWhite: Boolean,
               plies: Int, reason: String): RatedGame {
        val g = rate(_games.value, gameId, date, level, format, score, playerWhite, plies, reason)
        _games.value = _games.value + g
        persist(_games.value)
        return g
    }

    private fun ratingIn(list: List<RatedGame>, level: Int, format: GameFormat) =
        list.lastOrNull { it.level == level && it.format == format.name }?.ratingAfter ?: START

    private fun rate(list: List<RatedGame>, gameId: Long, date: Long, level: Int, format: GameFormat, score: Double,
                     playerWhite: Boolean, plies: Int, reason: String): RatedGame {
        val bot = Difficulty.of(level).elo
        val before = ratingIn(list, level, format)
        val n = list.count { it.level == level && it.format == format.name }
        val after = (before + kFactor(n) * (score - expected(before, bot))).roundToInt().coerceIn(100, 3500)
        return RatedGame(gameId, date, level, format.name, score, playerWhite, plies, bot, before, after, reason)
    }

    /** Rebuilds the ledger from saved games vs the computer (for players upgrading from older versions). */
    fun backfill(saved: List<SavedGame>): List<RatedGame> {
        var list = emptyList<RatedGame>()
        saved.filter { it.mode == "engine" && it.playerIsWhite != null && it.moves.size >= 2 }.sortedBy { it.date }.forEach { g ->
            val white = g.playerIsWhite!!
            val botName = if (white) g.black else g.white
            val level = Difficulty.entries.firstOrNull { botName.contains(it.title) }?.level ?: return@forEach
            val score = when (g.result) { "1-0" -> if (white) 1.0 else 0.0; "0-1" -> if (white) 0.0 else 1.0; "1/2-1/2" -> 0.5; else -> return@forEach }
            list = list + rate(list, g.id, g.date, level, parseFormat(g.timeControl), score, white, g.moves.size, g.reason)
        }
        return list
    }

    /** Parses a TimeControl.label ("5 + 3", "30s + 0", "1:30 + 0", "∞") back into its format. */
    fun parseFormat(label: String): GameFormat {
        val parts = label.split("+").map { it.trim() }
        if (parts.size != 2) return GameFormat.UNLIMITED
        val base = parts[0]
        val seconds = when {
            base.endsWith("s") -> base.dropLast(1).toIntOrNull()
            base.contains(":") -> base.split(":").let { (m, s) -> (m.toIntOrNull() ?: 0) * 60 + (s.toIntOrNull() ?: 0) }
            else -> base.toIntOrNull()?.times(60)
        } ?: return GameFormat.UNLIMITED
        return TimeControl(seconds, parts[1].toIntOrNull() ?: 0).format
    }

    internal fun clearForTests() { _games.value = emptyList() }

    private fun persist(list: List<RatedGame>) {
        val f = file ?: return
        runCatching { f.writeText(json.encodeToString(ListSerializer(RatedGame.serializer()), list)) }
    }
}
