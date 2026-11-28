package com.vchess.app

import com.vchess.app.engine.Difficulty
import com.vchess.app.engine.Eval
import com.vchess.app.engine.FallbackEngine
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineLogicTest {
    @Test fun evalDisplay() {
        assertEquals("+1.5", Eval(150).display)
        assertEquals("M3", Eval(mate = 3).display)
        assertTrue(Eval(300).whiteWinPct > 70)
        assertEquals(50.0, Eval(0).whiteWinPct, 0.01)
    }

    @Test fun fallbackFindsMateInOne() = runBlocking {
        val r = FallbackEngine().bestMove("6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1", Difficulty.STOCKFISH, null)
        assertEquals("a1a8", r.bestMove)
    }

    @Test fun fallbackTakesHangingQueen() = runBlocking {
        val r = FallbackEngine().bestMove("4k3/8/8/3q4/4P3/8/8/4K3 w - - 0 1", Difficulty.STOCKFISH, null)
        assertEquals("e4d5", r.bestMove)
    }
}
