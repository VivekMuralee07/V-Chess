package com.vchess.app

import com.vchess.app.chess.TimeControl
import com.vchess.app.online.LiveInfo
import com.vchess.app.online.MqttWsClient
import com.vchess.app.online.OnlineEvent
import com.vchess.app.online.OnlineSession
import com.vchess.app.online.OnlineStatus
import com.vchess.app.online.RoomInfo
import com.vchess.app.online.RoomMsg
import com.vchess.app.online.Topics
import com.vchess.app.online.onlineJson
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Quick pair and spectating against a broker (runs when MQTT_TEST_URL is set). */
@RunWith(RobolectricTestRunner::class)
class OnlineFeaturesTest {
    private val url = System.getenv("MQTT_TEST_URL")
    private fun decode(payload: String) = runCatching { onlineJson.decodeFromString(RoomMsg.serializer(), payload) }.getOrNull()
    private fun send(c: MqttWsClient, code: String, m: RoomMsg) = c.publish(Topics.room(code), onlineJson.encodeToString(RoomMsg.serializer(), m))

    @Test fun quickPairJoinsAWaitingQuickRoom() = runBlocking {
        assumeTrue(url != null)
        OnlineSession.configure("Seeker", url)
        val tc = TimeControl(120, 1)
        val code = "QP" + (1000..9999).random()
        val host = MqttWsClient(url!!, "qp-host"); assertTrue(host.connect())
        host.subscribe(Topics.room(code)); delay(200)
        host.publish(Topics.lobby(code), onlineJson.encodeToString(RoomInfo.serializer(),
            RoomInfo(code, "Waiting", "0-host", tc, "random", System.currentTimeMillis(), quick = true)), retain = true)
        delay(300)
        val join = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(20_000) { host.messages.first { decode(it.payload)?.type == "join" } } }
        val started = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(25_000) { OnlineSession.events.first { it is OnlineEvent.Started } } }
        OnlineSession.quickPair(tc)
        val j = decode(join.await().payload)!!
        send(host, code, RoomMsg("accept", "0-host", name = "Waiting", hostIsWhite = true, tc = tc, guest = j.from))
        val ev = started.await() as OnlineEvent.Started
        assertEquals("Waiting", ev.opponent)
        assertEquals(false, ev.iAmWhite)
        assertEquals(false, OnlineSession.quickSearching.value)
        OnlineSession.leave()
        host.publish(Topics.lobby(code), "", retain = true)
        delay(300); host.disconnect()
    }

    @Test fun quickPairOpensARoomWhenNobodyIsWaiting() = runBlocking {
        assumeTrue(url != null)
        OnlineSession.configure("Opener", url)
        val tc = TimeControl(45, 0)      // an unusual time control nobody else is seeking
        val watcher = MqttWsClient(url!!, "qp-watch"); assertTrue(watcher.connect())
        val listed = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(20_000) {
                watcher.messages.first { it.topic.startsWith("vchess/v1/lobby/") && it.payload.contains("\"quick\":true") && it.payload.contains("Opener") }
            }
        }
        watcher.subscribe(Topics.LOBBY_ALL)
        OnlineSession.quickPair(tc)
        val info = onlineJson.decodeFromString(RoomInfo.serializer(), listed.await().payload)
        assertEquals(tc, info.tc)
        assertEquals(OnlineStatus.WAITING_FOR_OPPONENT, OnlineSession.status.value)
        assertTrue(OnlineSession.quickSearching.value)
        OnlineSession.leave()
        delay(500)
        assertEquals(false, OnlineSession.quickSearching.value)
        watcher.disconnect()
    }

    @Test fun spectatorFollowsTheGame() = runBlocking {
        assumeTrue(url != null)
        OnlineSession.configure("Fan", url)
        val code = "SP" + (1000..9999).random()
        val host = MqttWsClient(url!!, "sp-host"); assertTrue(host.connect())
        host.subscribe(Topics.room(code)); delay(200)
        val watch = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(20_000) { host.messages.first { decode(it.payload)?.type == "watch" } } }
        OnlineSession.watch(LiveInfo(code, "Hosty", "Guesty", TimeControl(300, 3), System.currentTimeMillis()))
        val w = decode(watch.await().payload)!!
        // The host answers with a sync addressed to the spectator.
        send(host, code, RoomMsg("sync", "h-id", name = "Hosty", text = "Guesty", hostIsWhite = false, tc = TimeControl(300, 3), guest = w.from,
            moves = "e2e4 e7e5", whiteMs = 290_000, blackMs = 295_000))
        withTimeout(10_000) { OnlineSession.spectate.first { it?.synced == true } }
        assertEquals("Guesty", OnlineSession.spectate.value!!.white)
        send(host, code, RoomMsg("move", "g-id", uci = "g1f3", ply = 2, whiteMs = 288_000, blackMs = 295_000))
        withTimeout(10_000) { OnlineSession.spectate.first { it?.moves?.size == 3 } }
        // The host (Black) resigns.
        send(host, code, RoomMsg("resign", "h-id"))
        val ended = withTimeout(10_000) { OnlineSession.spectate.first { it?.ended != null } }!!
        assertEquals("Hosty resigned · 1-0", ended.ended)
        // Spectators never send "leave" (it would end the players' game).
        val sentLeave = async(start = CoroutineStart.UNDISPATCHED) {
            kotlinx.coroutines.withTimeoutOrNull(1500) { host.messages.first { decode(it.payload)?.type == "leave" } }
        }
        OnlineSession.stopWatching()
        assertEquals(null, sentLeave.await())
        host.disconnect()
    }
}
