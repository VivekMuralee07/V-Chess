package com.vchess.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class SavedGame(
    val id: Long,
    val date: Long,
    val mode: String,          // "engine", "local", "online"
    val white: String,
    val black: String,
    val result: String,        // 1-0, 0-1, 1/2-1/2
    val reason: String,
    val startFen: String,
    val moves: List<String>,   // UCI
    val pgn: String,
    val timeControl: String,
    val playerIsWhite: Boolean? = null,
)

object SavedGames {
    private val json = Json { ignoreUnknownKeys = true }
    private lateinit var file: File
    private val _games = MutableStateFlow<List<SavedGame>>(emptyList())
    val games: StateFlow<List<SavedGame>> = _games

    fun init(context: Context) {
        file = File(context.filesDir, "games.json")
        _games.value = runCatching { json.decodeFromString(ListSerializer(SavedGame.serializer()), file.readText()) }.getOrDefault(emptyList())
    }

    fun add(g: SavedGame) {
        _games.value = (listOf(g) + _games.value).take(300)
        persist()
    }

    /** Adds several games (newest first), skipping ones already saved with the same players and moves. */
    fun addAll(list: List<SavedGame>): Int {
        val seen = _games.value.map { Triple(it.white, it.black, it.moves) }.toHashSet()
        val fresh = list.filter { seen.add(Triple(it.white, it.black, it.moves)) }
        if (fresh.isEmpty()) return 0
        _games.value = (fresh + _games.value).sortedByDescending { it.date }.take(300)
        persist()
        return fresh.size
    }

    /** Merges a backup: keeps every game whose id is not already present. */
    fun restore(list: List<SavedGame>): Int {
        val ids = _games.value.map { it.id }.toHashSet()
        val fresh = list.filter { it.id !in ids }
        _games.value = (_games.value + fresh).sortedByDescending { it.date }.take(300)
        persist()
        return fresh.size
    }

    fun delete(id: Long) { _games.value = _games.value.filter { it.id != id }; persist() }
    fun byId(id: Long) = _games.value.firstOrNull { it.id == id }

    private fun persist() = runCatching {
        file.writeText(json.encodeToString(ListSerializer(SavedGame.serializer()), _games.value))
    }
}
