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

/** What a spectator sees of a game in progress. */
data class SpectateState(
    val code: String, val white: String, val black: String, val tc: TimeControl?,
    val moves: List<String> = emptyList(), val synced: Boolean = false,
    val whiteMs: Long = 0, val blackMs: Long = 0, val clockAt: Long = 0,
    val ended: String? = null,
)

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
    val live = MutableStateFlow<List<LiveInfo>>(emptyList())
    /** True while Quick pair is looking for an opponent. */
    val quickSearching = MutableStateFlow(false)
    /** Non-null while watching someone else's game. */
    val spectate = MutableStateFlow<SpectateState?>(null)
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
    private var quickTc: TimeControl? = null
    private var quickRoom = false
    private val quickTried = mutableSetOf<String>()
    private var spectating = false
    private var spectateHostId: String? = null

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
        lobby.value = emptyList(); live.value = emptyList()
        c.subscribe(Topics.LOBBY_ALL)
        c.subscribe(Topics.LIVE_ALL)
    }

    fun host(tc: TimeControl, hostColor: String, public: Boolean) = scope.launch { hostInternal(tc, hostColor, public, quick = false) }

    private suspend fun hostInternal(tc: TimeControl, hostColor: String, public: Boolean, quick: Boolean) {
        leaveInternal()
        val c = ensureClient() ?: return
        isHost = true; timeControl = tc; hostColorPref = hostColor; publicRoom = public; guestId = null; quickRoom = quick
        val code = newCode()
        roomCode.value = code
        c.subscribe(Topics.room(code))
        status.value = OnlineStatus.WAITING_FOR_OPPONENT
        if (public) jobs += scope.launch {
            while (isActive && status.value == OnlineStatus.WAITING_FOR_OPPONENT) {
                publishLobby(code); delay(if (quick) 20_000 else 45_000)
            }
        }
    }

    /**
     * Quick pair: joins a waiting Quick-pair room with the same time control, or opens one and
     * waits. If two players open rooms at the same moment, the one with the larger id joins the other.
     */
    fun quickPair(tc: TimeControl) = scope.launch {
        quickTried.clear(); quickTc = tc; quickSearching.value = true
        quickStep()
    }

    private suspend fun quickStep() {
        val tc = quickTc ?: return
        leaveInternal()
        val c = ensureClient() ?: run { stopQuick(); return }
        lobby.value = emptyList()
        c.subscribe(Topics.LOBBY_ALL)
        delay(2500)
        if (quickTc == null) return
        val match = lobby.value.filter { it.quick && it.tc == tc && it.code !in quickTried && System.currentTimeMillis() - it.updatedAt < 2 * 60_000 }
            .maxByOrNull { it.updatedAt }
        if (match != null) { quickTried += match.code; joinInternal(match.code) }
        else hostInternal(tc, "random", public = true, quick = true)
    }

    private fun stopQuick() { quickTc = null; quickSearching.value = false }

    private fun publishLobby(code: String) {
        val info = RoomInfo(code, myName, myId, timeControl, hostColorPref, System.currentTimeMillis(), quick = quickRoom)
        client?.publish(Topics.lobby(code), onlineJson.encodeToString(RoomInfo.serializer(), info), retain = true)
    }

    private fun clearLobby(code: String) { client?.publish(Topics.lobby(code), "", retain = true) }

    /** Lists a public game in progress so others can watch it. */
    private fun publishLive() {
        val code = roomCode.value ?: return
        if (!isHost || !publicRoom) return
        val (w, b) = if (iAmWhite) myName to opponentName else opponentName to myName
        client?.publish(Topics.live(code), onlineJson.encodeToString(LiveInfo.serializer(), LiveInfo(code, w, b, timeControl, System.currentTimeMillis())), retain = true)
    }

    private fun clearLive(code: String) { client?.publish(Topics.live(code), "", retain = true) }

    fun join(code: String) = scope.launch { stopQuick(); joinInternal(code) }

    private suspend fun joinInternal(code: String) {
        leaveInternal()
        val c = ensureClient() ?: return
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
            if (status.value != OnlineStatus.JOINING || roomCode.value != clean) return
            send(RoomMsg("join", myId, name = myName))
        }
        if (status.value == OnlineStatus.JOINING && quickTc != null) { quickStep(); return }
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
        publishLive()
        _events.tryEmit(OnlineEvent.Started(iAmWhite, opponentName, timeControl))
    }

    fun leave() = scope.launch { stopQuick(); leaveInternal() }

    /** Watch a live public game. Spectators only listen; they ask the host once for the moves so far. */
    fun watch(info: LiveInfo) = scope.launch {
        stopQuick()
        leaveInternal()
        val c = ensureClient() ?: return@launch
        if (status.value == OnlineStatus.CONNECTING) status.value = OnlineStatus.IDLE
        spectating = true; spectateHostId = null; spectateHostWhite = null; spectateHostName = null; spectateGuestName = null
        roomCode.value = info.code
        spectate.value = SpectateState(info.code, info.white, info.black, info.tc)
        c.subscribe(Topics.room(info.code))
        repeat(6) {
            delay(if (it == 0) 400 else 2500)
            if (!spectating || spectate.value?.synced == true) return@launch
            send(RoomMsg("watch", myId, name = myName))
        }
        if (spectating && spectate.value?.synced != true) {
            spectate.value = spectate.value?.copy(ended = "Couldn't reach the players — the game may have finished.")
        }
    }

    fun stopWatching() = scope.launch { leaveInternal() }

    private fun onSpectatorMessage(msg: RoomMsg) {
        val st = spectate.value ?: return
        val hw = spectateHostWhite
        fun sideOf(id: String): Boolean? = hw?.let { if (id == spectateHostId) it else !it }
        when (msg.type) {
            "sync" -> if (msg.guest == myId) {
                spectateHostId = msg.from; spectateHostWhite = msg.hostIsWhite
                spectateHostName = msg.name; spectateGuestName = msg.text
                val (w, b) = if (msg.hostIsWhite) msg.name to msg.text else msg.text to msg.name
                spectate.value = st.copy(white = w.ifBlank { st.white }, black = b.ifBlank { st.black }, tc = msg.tc ?: st.tc,
                    moves = msg.moves.split(" ").filter { it.isNotBlank() }, synced = true,
                    whiteMs = msg.whiteMs, blackMs = msg.blackMs, clockAt = System.currentTimeMillis(), ended = null)
            }
            "move" -> if (st.synced && st.ended == null) {
                when {
                    msg.ply == st.moves.size -> spectate.value = st.copy(moves = st.moves + msg.uci, whiteMs = msg.whiteMs, blackMs = msg.blackMs,
                        clockAt = System.currentTimeMillis())
                    msg.ply > st.moves.size -> send(RoomMsg("watch", myId, name = myName))   // missed a move: resync
                }
            }
            "resign" -> spectate.value = st.copy(ended = sideOf(msg.from)?.let { if (it) "${st.white} resigned · 0-1" else "${st.black} resigned · 1-0" }
                ?: "A player resigned")
            "draw_accept" -> spectate.value = st.copy(ended = "Draw agreed · ½-½")
            "flag" -> spectate.value = st.copy(ended = sideOf(msg.from)?.let { if (it) "${st.black} ran out of time · 1-0" else "${st.white} ran out of time · 0-1" }
                ?: "Game over on time")
            "leave" -> if (st.ended == null) spectate.value = st.copy(ended = "A player left the game")
            "rematch_accept" -> {
                // A rematch starts in the same room; the message says the host's new colour.
                val hostWhite = msg.hostIsWhite
                spectateHostWhite = hostWhite
                val h = spectateHostName ?: st.white; val g = spectateGuestName ?: st.black
                spectate.value = st.copy(white = if (hostWhite) h else g, black = if (hostWhite) g else h, moves = emptyList(), ended = null,
                    whiteMs = st.tc?.let { it.baseSeconds * 1000L } ?: 0, blackMs = st.tc?.let { it.baseSeconds * 1000L } ?: 0, clockAt = 0)
            }
        }
    }

    private var spectateHostWhite: Boolean? = null
    private var spectateHostName: String? = null
    private var spectateGuestName: String? = null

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
        if (roomCode.value != null && !spectating) {
            send(RoomMsg("leave", myId))
            if (isHost) roomCode.value?.let { clearLobby(it); clearLive(it) }
        }
        spectating = false
        spectate.value = null
        quickRoom = false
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
            var beat = 0
            while (isActive && status.value == OnlineStatus.PLAYING) {
                if (beat++ % 12 == 0) publishLive()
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
            // Quick pair race: both opened a room at once — the larger id joins the smaller one's room.
            val qt = quickTc
            if (fresh != null && qt != null && fresh.quick && fresh.tc == qt && isHost && status.value == OnlineStatus.WAITING_FOR_OPPONENT &&
                fresh.hostId < myId && fresh.code !in quickTried) {
                quickTried += fresh.code
                scope.launch { joinInternal(fresh.code) }
            }
            return
        }
        if (m.topic.startsWith("vchess/v1/live/")) {
            val code = m.topic.substringAfterLast('/')
            val info = if (m.payload.isBlank()) null else runCatching { onlineJson.decodeFromString(LiveInfo.serializer(), m.payload) }.getOrNull()
            val fresh = info?.takeIf { System.currentTimeMillis() - it.updatedAt < 3 * 60_000 && it.code != roomCode.value }
            live.value = (live.value.filter { it.code != code } + listOfNotNull(fresh)).sortedByDescending { it.updatedAt }
            return
        }
        val msg = runCatching { onlineJson.decodeFromString(RoomMsg.serializer(), m.payload) }.getOrNull() ?: return
        if (msg.from == myId) return
        if (spectating) { onSpectatorMessage(msg); return }
        if (msg.type == "watch") {
            // Only the host answers spectators, with a sync addressed to them alone.
            if (isHost && status.value == OnlineStatus.PLAYING) stateProvider?.invoke()?.let { st ->
                send(RoomMsg("sync", myId, name = myName, text = opponentName, hostIsWhite = iAmWhite, tc = timeControl, guest = msg.from,
                    moves = st.moves.joinToString(" "), whiteMs = st.whiteMs, blackMs = st.blackMs))
            }
            return
        }
        // A sync meant for a spectator is not for us.
        if (msg.type == "sync" && msg.guest.isNotEmpty() && msg.guest != myId) return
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
                        stopQuick()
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
                stopQuick()
                _events.tryEmit(OnlineEvent.Started(iAmWhite, opponentName, timeControl))
                startHeartbeat()
            }
            "reject" -> if (msg.guest == myId) {
                if (quickTc != null) { scope.launch { quickStep() }; return }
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
                publishLive()
                _events.tryEmit(OnlineEvent.Started(iAmWhite, opponentName, timeControl))
            }
            "leave" -> _events.tryEmit(OnlineEvent.OpponentLeft)
            "sync_req" -> stateProvider?.invoke()?.let { sendSync(it) }
            "sync" -> _events.tryEmit(OnlineEvent.Sync(msg.moves.split(" ").filter { it.isNotBlank() }, msg.whiteMs, msg.blackMs))
        }
    }
}
