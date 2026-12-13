package com.vchess.app.data

import com.vchess.app.ui.screens.importPgn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

/** Fetches a player's recent games from Lichess or Chess.com (public APIs, no login). */
object GameImport {
    enum class Source(val label: String) { LICHESS("Lichess"), CHESSCOM("Chess.com") }

    private val http by lazy { OkHttpClient.Builder().readTimeout(30, TimeUnit.SECONDS).build() }
    private val json = Json { ignoreUnknownKeys = true }
    private const val AGENT = "V-Chess Android app"

    class ImportException(message: String) : Exception(message)

    suspend fun fetch(source: Source, user: String, max: Int = 20): List<SavedGame> = withContext(Dispatchers.IO) {
        val name = user.trim()
        if (!Regex("[A-Za-z0-9_-]{2,30}").matches(name)) throw ImportException("Enter a valid username")
        val pgns = when (source) {
            Source.LICHESS -> splitPgns(get("https://lichess.org/api/games/user/${enc(name)}?max=$max&clocks=false&evals=false", "application/x-chess-pgn"))
            Source.CHESSCOM -> chessCom(name.lowercase(), max)
        }
        toGames(pgns, name)
    }

    private fun chessCom(name: String, max: Int): List<String> {
        val archives = json.parseToJsonElement(get("https://api.chess.com/pub/player/${enc(name)}/games/archives", "application/json"))
            .jsonObject["archives"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
        val out = mutableListOf<String>()
        for (url in archives.reversed()) {
            if (out.size >= max) break
            val games = json.parseToJsonElement(get(url, "application/json")).jsonObject["games"]?.jsonArray.orEmpty()
            games.reversed().forEach { g -> g.jsonObject["pgn"]?.jsonPrimitive?.content?.let { if (out.size < max) out += it } }
        }
        return out
    }

    private fun get(url: String, accept: String): String {
        val req = Request.Builder().url(url).header("Accept", accept).header("User-Agent", AGENT).build()
        http.newCall(req).execute().use { r ->
            if (r.code == 404) throw ImportException("Player not found")
            if (r.code == 429) throw ImportException("Too many requests — try again in a minute")
            if (!r.isSuccessful) throw ImportException("Server error ${r.code}")
            return r.body?.string().orEmpty()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Splits a multi-game PGN file into single games. */
    fun splitPgns(text: String): List<String> {
        val games = mutableListOf<String>()
        val cur = StringBuilder()
        var inMoves = false
        for (line in text.lineSequence()) {
            val t = line.trim()
            if (t.startsWith("[") && inMoves) { games += cur.toString(); cur.clear(); inMoves = false }
            if (t.isNotEmpty() && !t.startsWith("[")) inMoves = true
            cur.appendLine(line)
        }
        if (cur.isNotBlank()) games += cur.toString()
        return games.map { it.trim() }.filter { it.isNotEmpty() }
    }

    /** Parses PGNs into saved games; [user] decides which side the player had. */
    fun toGames(pgns: List<String>, user: String?): List<SavedGame> {
        val base = System.currentTimeMillis()
        return pgns.mapIndexedNotNull { i, pgn ->
            val g = runCatching { importPgn(pgn) }.getOrNull() ?: return@mapIndexedNotNull null
            val tags = Regex("""\[(\w+)\s+"([^"]*)"]""").findAll(pgn).associate { it.groupValues[1] to it.groupValues[2] }
            val date = parseDate(tags["UTCDate"] ?: tags["Date"], tags["UTCTime"] ?: tags["StartTime"]) ?: (base - i)
            val side = user?.let { u -> when { g.white.equals(u, true) -> true; g.black.equals(u, true) -> false; else -> null } }
            val site = tags["Site"].orEmpty()
            g.copy(id = base * 100 + i, date = date, mode = "import", playerIsWhite = side,
                reason = when {
                    site.contains("lichess", true) -> "Lichess"
                    site.contains("chess.com", true) -> "Chess.com"
                    else -> g.reason
                } + (tags["Termination"]?.let { " · $it" } ?: ""),
                timeControl = tags["TimeControl"]?.let(::formatTc) ?: g.timeControl)
        }
    }

    private fun parseDate(d: String?, t: String?): Long? {
        if (d == null || d.contains("?")) return null
        val f = SimpleDateFormat("yyyy.MM.dd HH:mm:ss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        return runCatching { f.parse("$d ${t ?: "00:00:00"}")?.time }.getOrNull()
    }

    /** "300+3" → "5+3", "600" → "10+0", "-" stays. */
    fun formatTc(tc: String): String {
        val parts = tc.split("+")
        val base = parts[0].toIntOrNull() ?: return tc
        val inc = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val mins = if (base % 60 == 0) (base / 60).toString() else "%.1f".format(base / 60.0)
        return "$mins+$inc"
    }
}
