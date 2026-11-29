package com.vchess.app

import com.vchess.app.chess.TimeControl
import com.vchess.app.data.OnlineResume
import com.vchess.app.online.MqttWsClient
import com.vchess.app.online.OnlineEvent
import com.vchess.app.online.OnlineSession
import com.vchess.app.online.RoomMsg
import com.vchess.app.online.SyncState
import com.vchess.app.online.Topics
import com.vchess.app.online.onlineJson
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Runs against a broker when MQTT_TEST_URL is set (e.g. ws://127.0.0.1:18884/mqtt). */
@RunWith(RobolectricTestRunner::class)
class OnlineResilienceTest {
    private val url = System.getenv("MQTT_TEST_URL")
    private fun typeOf(payload: String) = runCatching { onlineJson.decodeFromString(RoomMsg.serializer(), payload).type }.getOrNull()

    @Test fun clientReconnectsAndRestoresSubscriptions() = runBlocking {
        assumeTrue(url != null)
        val a = MqttWsClient(url!!, "rc-a"); val b = MqttWsClient(url, "rc-b")
        assertTrue(a.connect()); assertTrue(b.connect())
        a.subscribe("vchess/test/rc")
        delay(300)
        val back = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(20_000) { a.reconnected.first() } }
        a.simulateDrop()                                   // network loss
        back.await()                                       // healed automatically
        assertTrue(a.connected.value)
        delay(300)
        val got = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(10_000) { a.messages.first { it.topic == "vchess/test/rc" } } }
        b.publish("vchess/test/rc", "after-reconnect")
        assertEquals("after-reconnect", got.await().payload)  // subscription was restored
        a.disconnect(); b.disconnect()
    }

    @Test fun rejoinRequestsSyncAndAnswersOpponentSync() = runBlocking {
        assumeTrue(url != null)
        OnlineSession.configure("Guest", url)
        val code = "RJ" + (1000..9999).random()
        val host = MqttWsClient(url!!, "rj-host"); assertTrue(host.connect())
        host.subscribe(Topics.room(code)); delay(300)
        OnlineSession.stateProvider = { SyncState(listOf("e2e4", "e7e5"), 290_000, 295_000) }

        // 1) The rejoining player asks for a sync...
        val req = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(15_000) { host.messages.first { typeOf(it.payload) == "sync_req" } }
        }
        val syncEvent = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(20_000) { OnlineSession.events.first { it is OnlineEvent.Sync } } }
        OnlineSession.rejoin(OnlineResume(code, isHost = false, iAmWhite = false, opponent = "Host"), TimeControl(300, 3))
        req.await()
        // ...and the opponent answers with the moves it has (including one the guest missed).
        host.publish(Topics.room(code), onlineJson.encodeToString(RoomMsg.serializer(),
            RoomMsg("sync", "host-id", moves = "e2e4 e7e5 g1f3", whiteMs = 288_000, blackMs = 295_000)))
        val ev = syncEvent.await() as OnlineEvent.Sync
        assertEquals(listOf("e2e4", "e7e5", "g1f3"), ev.moves)

        // 2) When the opponent asks us, we answer with our state.
        val answer = async(start = CoroutineStart.UNDISPATCHED) {
            withTimeout(15_000) { host.messages.first { typeOf(it.payload) == "sync" } }
        }
        host.publish(Topics.room(code), onlineJson.encodeToString(RoomMsg.serializer(), RoomMsg("sync_req", "host-id")))
        val msg = onlineJson.decodeFromString(RoomMsg.serializer(), answer.await().payload)
        assertEquals("e2e4 e7e5", msg.moves)
        OnlineSession.leave(); host.disconnect()
    }

    @Test fun missedMoveIsAppliedToTheBoardAfterRejoin() {
        assumeTrue(url != null)
        OnlineSession.configure("Guest", url)
        val vm = com.vchess.app.game.GameViewModel(androidx.test.core.app.ApplicationProvider.getApplicationContext())
        // Saved game: we are Black, White's 1.e4 is on the board; White then played ...the guest missed 2.Nf3 after 1...e5.
        val saved = com.vchess.app.data.ActiveGame("ONLINE", com.vchess.app.chess.START_FEN, listOf("e2e4", "e7e5"), 290_000, 295_000,
            TimeControl(300, 3), 5, false, "Host", "Guest", true, 0, 0L, OnlineResume("RM" + (1000..9999).random(), false, false, "Host"))
        val code = saved.online!!.roomCode
        val host = MqttWsClient(url!!, "rm-host")
        runBlocking { assertTrue(host.connect()); host.subscribe(Topics.room(code)); delay(300) }
        val sawReq = java.util.concurrent.CountDownLatch(1)
        val listener = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            host.messages.collect { if (typeOf(it.payload) == "sync_req") sawReq.countDown() }
        }
        assertTrue(vm.resume(saved))
        assertTrue("no sync request after rejoin", sawReq.await(15, java.util.concurrent.TimeUnit.SECONDS))
        host.publish(Topics.room(code), onlineJson.encodeToString(RoomMsg.serializer(),
            RoomMsg("sync", "host-id", moves = "e2e4 e7e5 g1f3", whiteMs = 288_000, blackMs = 295_000)))
        val end = System.currentTimeMillis() + 15_000
        while (vm.model.plies.size < 3 && System.currentTimeMillis() < end) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(50, java.util.concurrent.TimeUnit.MILLISECONDS); Thread.sleep(10)
        }
        assertEquals("missed move not applied", listOf("e2e4", "e7e5", "g1f3"), vm.model.plies.map { it.uci })
        assertEquals(288_000L, vm.whiteMs)
        listener.cancel(); OnlineSession.leave(); host.disconnect()
    }
}
