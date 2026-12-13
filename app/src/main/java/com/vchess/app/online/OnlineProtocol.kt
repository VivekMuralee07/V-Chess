package com.vchess.app.online

import com.vchess.app.chess.TimeControl
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

val onlineJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; classDiscriminator = "t" }

/** Public lobby listing (retained message on vchess/v1/lobby/<code>). */
@Serializable
data class RoomInfo(
    val code: String,
    val host: String,
    val hostId: String,
    val tc: TimeControl,
    val hostColor: String, // "white" | "black" | "random"
    val updatedAt: Long,
    /** Created by Quick pair: auto-matched with others searching for the same time control. */
    val quick: Boolean = false,
)

/** A public game in progress that can be watched (retained message on vchess/v1/live/<code>). */
@Serializable
data class LiveInfo(
    val code: String,
    val white: String,
    val black: String,
    val tc: TimeControl,
    val updatedAt: Long,
)

@Serializable
data class RoomMsg(
    val type: String,           // join, accept, reject, move, resign, draw_offer, draw_accept, draw_decline,
                                // chat, rematch_offer, rematch_accept, ping, leave, flag, sync_req, sync,
                                // watch (a spectator asks the host for a sync addressed to it)
    val from: String,
    val name: String = "",
    val uci: String = "",
    val ply: Int = 0,
    val whiteMs: Long = 0,
    val blackMs: Long = 0,
    val hostIsWhite: Boolean = true,
    val tc: TimeControl? = null,
    val text: String = "",
    val guest: String = "",
    val moves: String = "",     // sync: full move list (UCI, space-separated)
)

/** Our side of the game, sent to a reconnecting opponent. */
data class SyncState(val moves: List<String>, val whiteMs: Long, val blackMs: Long)

object Topics {
    private const val ROOT = "vchess/v1"
    fun lobby(code: String) = "$ROOT/lobby/$code"
    const val LOBBY_ALL = "$ROOT/lobby/+"
    fun live(code: String) = "$ROOT/live/$code"
    const val LIVE_ALL = "$ROOT/live/+"
    fun room(code: String) = "$ROOT/room/$code"
}

val DEFAULT_BROKERS = listOf(
    "wss://broker.emqx.io:8084/mqtt",
    "wss://broker.hivemq.com:8884/mqtt",
    "wss://test.mosquitto.org:8081/mqtt",
)
