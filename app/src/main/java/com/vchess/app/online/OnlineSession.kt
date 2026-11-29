package com.vchess.app.online

import com.vchess.app.chess.TimeControl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.random.Random

enum class OnlineStatus { IDLE, CONNECTING, WAITING_FOR_OPPONENT, JOINING, PLAYING, FAILED, CLOSED }

sealed class OnlineEvent {
    data class Started(val iAmWhite: Boolean, val opponent: String, val tc: TimeControl) : OnlineEvent()
    data class OpponentMove(val uci: String, val ply: Int, val whiteMs: Long, val blackMs: Long) : OnlineEvent()
    data object OpponentResigned : OnlineEvent()
    data object DrawOffered : OnlineEvent()
    data object DrawAccepted : OnlineEvent()
    data object DrawDeclined : OnlineEvent()
    data object OpponentFlagged : OnlineEvent()
    data class Chat(val from: String, val text: String) : OnlineEvent()
    data object RematchOffered : OnlineEvent()
    data object RematchAccepted : OnlineEvent()
    data object OpponentLeft : OnlineEvent()
    data class Error(val message: String) : OnlineEvent()
    /** The opponent's view of the game after a reconnect. */
    data class Sync(val moves: List<String>, val whiteMs: Long, val blackMs: Long) : OnlineEvent()
    /** Opponent went quiet (false) or was heard again (true). */
    data class OpponentConnection(val connected: Boolean) : OnlineEvent()
}

/**
 * One online room. The host creates a code (optionally listed in the public lobby);
 * the guest joins by code. All traffic goes through the room topic; each side ignores
 * its own echoes.
 */
object OnlineSession {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Stable across app restarts so a player can rejoin their room as themselves. */
    val myId: String by lazy {
        com.vchess.app.data.Prefs.getString("onlineId") ?: UUID.randomUUID().toString().take(12).also { com.vchess.app.data.Prefs.putString("onlineId", it) }
    }
    /** Supplies our move list and clocks when the opponent asks to resync (set by the game screen). */
    @Volatile var stateProvider: (() -> SyncState?)? = null
    /** Our own connection to the relay (false while reconnecting). */
    val connection = MutableStateFlow(true)
    private var opponentQuiet = false
    private var client: MqttWsClient? = null
    private var jobs = mutableListOf<Job>()

    val status = MutableStateFlow(OnlineStatus.IDLE)
    val roomCode = MutableStateFlow<String?>(null)
    val lobby = MutableStateFlow<List<RoomInfo>>(emptyList())
    private val _events = MutableSharedFlow<OnlineEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<OnlineEvent> = _events

    var isHost = false; private set
    var myName = "Player"; private set
    var opponentName = ""; private set
    var timeControl = TimeControl(300, 3); private set
    var iAmWhite = true; private set
    private var hostColorPref = "random"
    private var publicRoom = true
    private var guestId: String? = null
    private var lastSeen = 0L
    private var brokers: List<String> = DEFAULT_BROKERS

    fun configure(name: String, brokerUrl: String?) {
        myName = name.ifBlank { "Player" }
        brokers = listOfNotNull(brokerUrl?.takeIf { it.isNotBlank() }) + DEFAULT_BROKERS
    }

    private suspend fun ensureClient(): MqttWsClient? {
        client?.let { if (it.connected.value) return it }
        status.value = OnlineStatus.CONNECTING
        for (url in brokers.distinct()) {
            val c = MqttWsClient(url, "vchess-$myId-${Random.nextInt(1000)}")
            if (c.connect()) {
                client = c
                connection.value = true
                jobs += scope.launch { c.messages.collect { onMessage(it) } }
                jobs += scope.launch { c.connected.collect { connection.value = it } }
                // After a dropped connection heals, ask the opponent for anything we missed.
                jobs += scope.launch { c.reconnected.collect { if (status.value == OnlineStatus.PLAYING) send(RoomMsg("sync_req", myId)) } }
                return c
            }
        }
        status.value = OnlineStatus.FAILED
        _events.tryEmit(OnlineEvent.Error("Couldn't reach the multiplayer server. Check your connection."))
        return null
    }

    fun newCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..6).map { alphabet[Random.nextInt(alphabet.length)] }.joinToString("")
    }

    fun refreshLobby() = scope.launch {
        val c = ensureClient() ?: return@launch
        if (status.value == OnlineStatus.CONNECTING) status.value = OnlineStatus.IDLE
        lobby.value = emptyList()
        c.subscribe(Topics.LOBBY_ALL)
    }

    fun host(tc: TimeControl, hostColor: String, public: Boolean) = scope.launch {
        leaveInternal()
        val c = ensureClient() ?: return@launch
        isHost = true; timeControl = tc; hostColorPref = hostColor; publicRoom = public; guestId = null
        val code = newCode()
        roomCode.value = code
        c.subscribe(Topics.room(code))
        status.value = OnlineStatus.WAITING_FOR_OPPONENT
        if (public) jobs += scope.launch {
            while (isActive && status.value == OnlineStatus.WAITING_FOR_OPPONENT) {
                publishLobby(code); delay(45_000)
            }
        }
    }

    private fun publishLobby(code: String) {
        val info = RoomInfo(code, myName, myId, timeControl, hostColorPref, System.currentTimeMillis())
        client?.publish(Topics.lobby(code), onlineJson.encodeToString(RoomInfo.serializer(), info), retain = true)
    }

    private fun clearLobby(code: String) { client?.publish(Topics.lobby(code), "", retain = true) }

    fun join(code: String) = scope.launch {
        leaveInternal()
        val c = ensureClient() ?: return@launch
        isHost = false
        val clean = code.trim().uppercase()
        roomCode.value = clean
        c.subscribe(Topics.room(clean))
        status.value = OnlineStatus.JOINING
        delay(400)
        send(RoomMsg("join", myId, name = myName))
        // Retry join a few times in case the host's subscription was briefly offline.
        repeat(5) {
            delay(3000)
            if (status.value != OnlineStatus.JOINING) return@launch
            send(RoomMsg("join", myId, name = myName))
        }
        if (status.value == OnlineStatus.JOINING) {
            status.value = OnlineStatus.FAILED
            _events.tryEmit(OnlineEvent.Error("Room $clean not found or the host is offline."))
        }
    }

    private fun send(msg: RoomMsg) {
        val code = roomCode.value ?: return
        client?.publish(Topics.room(code), onlineJson.encodeToString(RoomMsg.serializer(), msg))
    }

    fun sendMove(uci: String, ply: Int, whiteMs: Long, blackMs: Long) =
        send(RoomMsg("move", myId, uci = uci, ply = ply, whiteMs = whiteMs, blackMs = blackMs))
    fun resign() = send(RoomMsg("resign", myId))
    fun offerDraw() = send(RoomMsg("draw_offer", myId))
    fun answerDraw(accept: Boolean) = send(RoomMsg(if (accept) "draw_accept" else "draw_decline", myId))
    fun claimFlag() = send(RoomMsg("flag", myId))
    fun chat(text: String) = send(RoomMsg("chat", myId, name = myName, text = text.take(200)))
    fun offerRematch() = send(RoomMsg("rematch_offer", myId))
    fun acceptRematch() {
        iAmWhite = !iAmWhite
        send(RoomMsg("rematch_accept", myId, hostIsWhite = if (isHost) iAmWhite else !iAmWhite))
        _events.tryEmit(OnlineEvent.Started(iAmWhite, opponentName, timeControl))
    }

    fun leave() = scope.launch { leaveInternal() }

    /** Details needed to rejoin the current room after the app restarts (null if not playing). */
    fun resumeInfo(): com.vchess.app.data.OnlineResume? {
        val code = roomCode.value ?: return null
        if (status.value != OnlineStatus.PLAYING) return null
        return com.vchess.app.data.OnlineResume(code, isHost, iAmWhite, opponentName)
    }

    /** Rejoins a room we were playing in (after the app was closed) and asks the opponent to resync. */
    fun rejoin(r: com.vchess.app.data.OnlineResume, tc: TimeControl) = scope.launch {
        val c = ensureClient() ?: return@launch
        isHost = r.isHost; iAmWhite = r.iAmWhite; opponentName = r.opponent; timeControl = tc
        roomCode.value = r.roomCode
        c.subscribe(Topics.room(r.roomCode))
        status.value = OnlineStatus.PLAYING
        delay(300)
        send(RoomMsg("sync_req", myId))
        startHeartbeat()
    }

    fun sendSync(state: SyncState) =
        send(RoomMsg("sync", myId, moves = state.moves.joinToString(" "), whiteMs = state.whiteMs, blackMs = state.blackMs))

    /** Called when the app returns to the foreground: heal a dropped connection right away. */
    fun ensureConnected() {
        val c = client ?: return
        if (!c.connected.value && status.value == OnlineStatus.PLAYING) c.scheduleReconnect()
    }

    private fun leaveInternal() {
        if (roomCode.value != null) {
            send(RoomMsg("leave", myId))
            if (isHost) roomCode.value?.let { clearLobby(it) }
        }
        jobs.drop(1).forEach { it.cancel() }
        jobs = jobs.take(1).toMutableList()
        roomCode.value = null
        guestId = null
        status.value = OnlineStatus.IDLE
    }

    private fun startHeartbeat() {
        lastSeen = System.currentTimeMillis()
        opponentQuiet = false
        jobs += scope.launch {
            while (isActive && status.value == OnlineStatus.PLAYING) {
                send(RoomMsg("ping", myId))
                delay(5_000)
                // While our own connection is down we can't hear the opponent: don't count that against them.
                if (!connection.value) { lastSeen = System.currentTimeMillis(); continue }
                val silent = System.currentTimeMillis() - lastSeen
                if (silent > 25_000 && !opponentQuiet) { opponentQuiet = true; _events.tryEmit(OnlineEvent.OpponentConnection(false)) }
                if (silent > 120_000) { _events.tryEmit(OnlineEvent.OpponentLeft); break }
            }
        }
    }

    private fun onMessage(m: MqttWsClient.Message) {
        if (m.topic.startsWith("vchess/v1/lobby/")) {
            val code = m.topic.substringAfterLast('/')
            val info = if (m.payload.isBlank()) null else runCatching { onlineJson.decodeFromString(RoomInfo.serializer(), m.payload) }.getOrNull()
            val fresh = info?.takeIf { System.currentTimeMillis() - it.updatedAt < 10 * 60_000 && it.hostId != myId }
            lobby.value = (lobby.value.filter { it.code != code } + listOfNotNull(fresh)).sortedByDescending { it.updatedAt }
            return
        }
        val msg = runCatching { onlineJson.decodeFromString(RoomMsg.serializer(), m.payload) }.getOrNull() ?: return
        if (msg.from == myId) return
        lastSeen = System.currentTimeMillis()
        if (opponentQuiet) { opponentQuiet = false; _events.tryEmit(OnlineEvent.OpponentConnection(true)) }
        when (msg.type) {
            "join" -> if (isHost) {
                if (guestId == null || guestId == msg.from) {
                    guestId = msg.from
                    opponentName = msg.name.ifBlank { "Guest" }
                    iAmWhite = when (hostColorPref) { "white" -> true; "black" -> false; else -> Random.nextBoolean() }
                    send(RoomMsg("accept", myId, name = myName, hostIsWhite = iAmWhite, tc = timeControl, guest = msg.from))
                    roomCode.value?.let { clearLobby(it) }
                    if (status.value != OnlineStatus.PLAYING) {
                        status.value = OnlineStatus.PLAYING
                        _events.tryEmit(OnlineEvent.Started(iAmWhite, opponentName, timeControl))
                        startHeartbeat()
                    }
                } else send(RoomMsg("reject", myId, guest = msg.from, text = "Room is full"))
            }
            "accept" -> if (!isHost && msg.guest == myId && status.value == OnlineStatus.JOINING) {
                opponentName = msg.name.ifBlank { "Host" }
                iAmWhite = !msg.hostIsWhite
                timeControl = msg.tc ?: timeControl
                status.value = OnlineStatus.PLAYING
                _events.tryEmit(OnlineEvent.Started(iAmWhite, opponentName, timeControl))
                startHeartbeat()
            }
            "reject" -> if (msg.guest == myId) {
                status.value = OnlineStatus.FAILED
                _events.tryEmit(OnlineEvent.Error(msg.text.ifBlank { "Room is full" }))
            }
            "move" -> _events.tryEmit(OnlineEvent.OpponentMove(msg.uci, msg.ply, msg.whiteMs, msg.blackMs))
            "resign" -> _events.tryEmit(OnlineEvent.OpponentResigned)
            "draw_offer" -> _events.tryEmit(OnlineEvent.DrawOffered)
            "draw_accept" -> _events.tryEmit(OnlineEvent.DrawAccepted)
            "draw_decline" -> _events.tryEmit(OnlineEvent.DrawDeclined)
            "flag" -> _events.tryEmit(OnlineEvent.OpponentFlagged)
            "chat" -> _events.tryEmit(OnlineEvent.Chat(msg.name, msg.text))
            "rematch_offer" -> _events.tryEmit(OnlineEvent.RematchOffered)
            "rematch_accept" -> {
                iAmWhite = if (isHost) msg.hostIsWhite else !msg.hostIsWhite
                _events.tryEmit(OnlineEvent.RematchAccepted)
                _events.tryEmit(OnlineEvent.Started(iAmWhite, opponentName, timeControl))
            }
            "leave" -> _events.tryEmit(OnlineEvent.OpponentLeft)
            "sync_req" -> stateProvider?.invoke()?.let { sendSync(it) }
            "sync" -> _events.tryEmit(OnlineEvent.Sync(msg.moves.split(" ").filter { it.isNotBlank() }, msg.whiteMs, msg.blackMs))
        }
    }
}
