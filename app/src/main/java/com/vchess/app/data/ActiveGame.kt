package com.vchess.app.data

import android.content.Context
import com.vchess.app.chess.TimeControl
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** Online room details needed to rejoin after the app was closed. */
@Serializable
data class OnlineResume(val roomCode: String, val isHost: Boolean, val iAmWhite: Boolean, val opponent: String)

/** Snapshot of the game in progress, saved after every move and when the app goes to the background. */
@Serializable
data class ActiveGame(
    val mode: String,               // GameMode.name
    val startFen: String,
    val moves: List<String>,        // UCI
    val whiteMs: Long,
    val blackMs: Long,
    val tc: TimeControl,
    val level: Int,
    val playerWhite: Boolean?,
    val whiteName: String,
    val blackName: String,
    val rated: Boolean,
    val hintsUsed: Int,
    val savedAt: Long,
    val online: OnlineResume? = null,
)

object ActiveGameStore {
    private val json = Json { ignoreUnknownKeys = true }
    private var file: File? = null
    private val _current = MutableStateFlow<ActiveGame?>(null)
    val current: StateFlow<ActiveGame?> = _current

    fun init(context: Context) {
        val f = File(context.filesDir, "active_game.json"); file = f
        _current.value = runCatching { json.decodeFromString(ActiveGame.serializer(), f.readText()) }.getOrNull()
    }

    fun save(g: ActiveGame) {
        _current.value = g
        runCatching { file?.writeText(json.encodeToString(ActiveGame.serializer(), g)) }
    }

    fun clear() {
        _current.value = null
        runCatching { file?.delete() }
    }
}
