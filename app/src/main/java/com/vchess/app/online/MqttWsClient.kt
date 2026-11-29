package com.vchess.app.online

import android.util.Log
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

/**
 * Minimal MQTT 3.1.1 client over WebSockets (QoS 0 + retained messages), enough for
 * room-based chess matchmaking through any public broker. No server code is needed.
 */
class MqttWsClient(private val url: String, private val clientId: String) {
    data class Message(val topic: String, val payload: String, val retained: Boolean)

    private val http = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var ws: WebSocket? = null
    private var buffer = ByteArray(0)
    private var connAck: CompletableDeferred<Boolean>? = null
    private var keepAlive: Job? = null
    private var packetId = 1

    private val _messages = MutableSharedFlow<Message>(extraBufferCapacity = 256)
    val messages: SharedFlow<Message> = _messages
    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected
    /** Emits after the connection dropped and was re-established (subscriptions already restored). */
    private val _reconnected = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val reconnected: SharedFlow<Unit> = _reconnected

    private val subscriptions = java.util.concurrent.CopyOnWriteArraySet<String>()
    @Volatile private var userClosed = false
    @Volatile private var everConnected = false
    private var reconnectJob: Job? = null

    /** First connection. Later drops are healed automatically by [scheduleReconnect]. */
    suspend fun connect(timeoutMs: Long = 10_000): Boolean {
        userClosed = false
        val ok = openSocket(timeoutMs)
        if (ok) everConnected = true
        return ok
    }

    private suspend fun openSocket(timeoutMs: Long): Boolean {
        val ack = CompletableDeferred<Boolean>()
        connAck = ack
        buffer = ByteArray(0)
        val req = Request.Builder().url(url).header("Sec-WebSocket-Protocol", "mqtt").build()
        val socket = http.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(connectPacket().toByteString())
            }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) = onBytes(bytes.toByteArray())
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                Log.w("Mqtt", "failure: ${t.message}")
                if (webSocket === ws) onDropped()
                ack.complete(false)
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (webSocket === ws) onDropped()
                ack.complete(false)
            }
        })
        ws = socket
        val ok = withTimeoutOrNull(timeoutMs) { ack.await() } ?: false
        if (ok) {
            _connected.value = true
            keepAlive?.cancel()
            keepAlive = scope.launch {
                while (isActive) { delay(25_000); ws?.send(byteArrayOf(0xC0.toByte(), 0).toByteString()) }
            }
            subscriptions.forEach { sendSubscribe(it) }
        } else socket.cancel()
        return ok
    }

    private fun onDropped() {
        _connected.value = false
        keepAlive?.cancel()
        if (!userClosed && everConnected) scheduleReconnect()
    }

    /** Reconnects with exponential backoff (1 s .. 30 s) until connected or [disconnect] is called. */
    fun scheduleReconnect() {
        if (reconnectJob?.isActive == true || userClosed) return
        reconnectJob = scope.launch {
            var wait = 1000L
            while (isActive && !userClosed && !_connected.value) {
                delay(wait)
                if (openSocket(10_000)) { _reconnected.tryEmit(Unit); break }
                wait = (wait * 2).coerceAtMost(30_000)
            }
        }
    }

    /** Test hook: drop the socket as a network loss would. */
    internal fun simulateDrop() { ws?.cancel() }

    fun subscribe(topic: String) {
        subscriptions.add(topic)
        sendSubscribe(topic)
    }

    private fun sendSubscribe(topic: String) {
        val body = ByteArrayOutputStream()
        val id = packetId++
        body.write(id shr 8); body.write(id and 0xFF)
        writeString(body, topic); body.write(0)
        ws?.send(packet(0x82, body.toByteArray()).toByteString())
    }

    fun publish(topic: String, payload: String, retain: Boolean = false) {
        val body = ByteArrayOutputStream()
        writeString(body, topic)
        body.write(payload.toByteArray(Charsets.UTF_8))
        ws?.send(packet(0x30 or (if (retain) 1 else 0), body.toByteArray()).toByteString())
    }

    fun disconnect() {
        userClosed = true
        reconnectJob?.cancel()
        keepAlive?.cancel()
        ws?.send(byteArrayOf(0xE0.toByte(), 0).toByteString())
        ws?.close(1000, "bye")
        _connected.value = false
    }

    // ---- framing ----
    private fun connectPacket(): ByteArray {
        val body = ByteArrayOutputStream()
        writeString(body, "MQTT")
        body.write(4)          // protocol level 3.1.1
        body.write(0x02)       // clean session
        body.write(0); body.write(60) // keep-alive seconds
        writeString(body, clientId)
        return packet(0x10, body.toByteArray())
    }

    private fun packet(header: Int, body: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(header)
        var len = body.size
        do {
            var digit = len % 128; len /= 128
            if (len > 0) digit = digit or 0x80
            out.write(digit)
        } while (len > 0)
        out.write(body)
        return out.toByteArray()
    }

    private fun writeString(out: ByteArrayOutputStream, s: String) {
        val b = s.toByteArray(Charsets.UTF_8)
        out.write(b.size shr 8); out.write(b.size and 0xFF); out.write(b)
    }

    @Synchronized
    private fun onBytes(data: ByteArray) {
        buffer += data
        while (true) {
            if (buffer.size < 2) return
            var mult = 1; var len = 0; var i = 1
            while (true) {
                if (i >= buffer.size) return
                val d = buffer[i].toInt() and 0xFF
                len += (d and 0x7F) * mult; mult *= 128; i++
                if (d and 0x80 == 0) break
            }
            if (buffer.size < i + len) return
            val header = buffer[0].toInt() and 0xFF
            val body = buffer.copyOfRange(i, i + len)
            buffer = buffer.copyOfRange(i + len, buffer.size)
            handle(header, body)
        }
    }

    private fun handle(header: Int, body: ByteArray) {
        when (header shr 4) {
            2 -> connAck?.complete(body.size >= 2 && body[1].toInt() == 0)
            3 -> {
                val tl = ((body[0].toInt() and 0xFF) shl 8) or (body[1].toInt() and 0xFF)
                val topic = String(body, 2, tl, Charsets.UTF_8)
                var off = 2 + tl
                if ((header shr 1) and 3 > 0) off += 2
                val payload = String(body, off, body.size - off, Charsets.UTF_8)
                _messages.tryEmit(Message(topic, payload, header and 1 == 1))
            }
        }
    }
}
