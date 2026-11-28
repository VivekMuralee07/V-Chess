package com.vchess.app

import com.vchess.app.chess.TimeControl
import com.vchess.app.online.RoomInfo
import com.vchess.app.online.RoomMsg
import com.vchess.app.online.onlineJson
import org.junit.Assert.assertEquals
import org.junit.Test

class MqttFramingTest {
    @Test fun protocolRoundTrip() {
        val m = RoomMsg("move", "abc", uci = "e2e4", ply = 0, whiteMs = 1000, blackMs = 2000)
        val back = onlineJson.decodeFromString(RoomMsg.serializer(), onlineJson.encodeToString(RoomMsg.serializer(), m))
        assertEquals(m, back)
        val r = RoomInfo("ABC123", "Host", "id", TimeControl(180, 2), "random", 1L)
        assertEquals(r, onlineJson.decodeFromString(RoomInfo.serializer(), onlineJson.encodeToString(RoomInfo.serializer(), r)))
    }
}
