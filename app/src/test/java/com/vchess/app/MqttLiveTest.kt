package com.vchess.app

import com.vchess.app.online.MqttWsClient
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

/** Runs only when MQTT_TEST_URL points at a broker, e.g. ws://127.0.0.1:18884/mqtt */
class MqttLiveTest {
    private val url = System.getenv("MQTT_TEST_URL")

    @Test fun publishSubscribeAndRetained() = runBlocking {
        assumeTrue(url != null)
        val host = MqttWsClient(url!!, "test-host")
        val guest = MqttWsClient(url, "test-guest")
        assertTrue(host.connect()); assertTrue(guest.connect())

        // Retained lobby entry is delivered to late subscribers.
        host.publish("vchess/v1/lobby/TEST01", """{"code":"TEST01"}""", retain = true)
        delay(300)
        val lobby = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(5000) { guest.messages.first { it.topic == "vchess/v1/lobby/TEST01" } } }
        guest.subscribe("vchess/v1/lobby/+")
        val l = lobby.await()
        assertTrue(l.retained); assertEquals("""{"code":"TEST01"}""", l.payload)

        // Room traffic both ways, including a large payload (multi-byte remaining length).
        host.subscribe("vchess/v1/room/TEST01"); guest.subscribe("vchess/v1/room/TEST01")
        delay(300)
        val big = "x".repeat(20_000)
        val got = async(start = CoroutineStart.UNDISPATCHED) { withTimeout(5000) { host.messages.first { it.topic.endsWith("TEST01") && it.payload.startsWith("{\"t\":\"big") } } }
        guest.publish("vchess/v1/room/TEST01", "{\"t\":\"big\",\"d\":\"$big\"}")
        assertEquals(20_000 + 18, got.await().payload.length)

        host.publish("vchess/v1/lobby/TEST01", "", retain = true)
        host.disconnect(); guest.disconnect()
    }
}
