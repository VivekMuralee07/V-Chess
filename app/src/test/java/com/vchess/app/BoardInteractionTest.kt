package com.vchess.app

import androidx.test.core.app.ApplicationProvider
import com.vchess.app.chess.TimeControl
import com.vchess.app.chess.sqFromName
import com.vchess.app.data.ActiveGameStore
import com.vchess.app.data.Prefs
import com.vchess.app.engine.Difficulty
import com.vchess.app.game.GameViewModel
import io.github.alluhemanth.chess.core.piece.PieceColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class BoardInteractionTest {
    private fun vm() = GameViewModel(ApplicationProvider.getApplicationContext())
    private fun GameViewModel.tapMove(u: String) { onSquareTap(sqFromName(u.substring(0, 2))); onSquareTap(sqFromName(u.substring(2, 4))) }
    private fun until(timeoutMs: Long = 60_000, cond: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) { if (cond()) return true; ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS); Thread.sleep(10) }
        return cond()
    }
    @Before fun clean() { ActiveGameStore.clear(); Prefs.update { it.copy(premoves = true, confirmMoves = false) } }

    @Test fun premoveIsPlayedWhenOpponentHasMoved() {
        val v = vm()
        v.startEngineGame(Difficulty.CLUB, PieceColor.WHITE, TimeControl(300, 3))
        v.tapMove("e2e4")
        assertTrue("pre-moves should be possible on the engine's turn", v.canPremove)
        v.tapMove("g1f3")                     // queue Nf3 while the engine thinks
        assertNotNull("pre-move not queued", v.premove)
        assertTrue("pre-move not played", until { v.model.plies.size >= 3 })
        assertEquals("g1f3", v.model.plies[2].uci)
        assertNull(v.premove)
    }

    @Test fun illegalPremoveIsDropped() {
        val v = vm()
        v.startEngineGame(Difficulty.CLUB, PieceColor.WHITE, TimeControl(300, 3))
        v.tapMove("e2e4")
        v.tapMove("e4e5")                     // may become illegal if Black blocks with ...e5
        assertTrue(until { v.model.plies.size >= 2 })
        assertTrue(until { v.premove == null })
        // Either it was legal and got played, or it was dropped; never left hanging or played illegally.
        assertTrue(v.model.plies.size in 2..3)
    }

    @Test fun confirmMoveHoldsUntilConfirmed() {
        Prefs.update { it.copy(confirmMoves = true) }
        val v = vm()
        v.startEngineGame(Difficulty.CLUB, PieceColor.WHITE, TimeControl.UNLIMITED)
        v.tapMove("d2d4")
        assertEquals("d2d4", v.pendingConfirm)
        assertEquals(0, v.model.plies.size)
        v.cancelPending()
        assertNull(v.pendingConfirm); assertEquals(0, v.model.plies.size)
        v.tapMove("d2d4"); v.confirmPending()
        assertEquals(1, v.model.plies.size)
        Prefs.update { it.copy(confirmMoves = false) }
    }

    @Test fun moveTimesAreRecorded() {
        val v = vm()
        v.startLocalGame(TimeControl(300, 0))
        Thread.sleep(30); v.tapMove("e2e4"); Thread.sleep(30); v.tapMove("e7e5")
        assertEquals(2, v.moveTimes.size)
        assertTrue(v.moveTimes.all { it >= 20 })
    }
}
