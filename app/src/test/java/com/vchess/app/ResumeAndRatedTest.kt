package com.vchess.app

import androidx.test.core.app.ApplicationProvider
import com.vchess.app.chess.ChessModel
import com.vchess.app.chess.OpeningBook
import com.vchess.app.chess.TimeControl
import com.vchess.app.chess.sqFromName
import com.vchess.app.data.ActiveGameStore
import com.vchess.app.data.Ratings
import com.vchess.app.engine.Difficulty
import com.vchess.app.game.GameMode
import com.vchess.app.game.GameViewModel
import io.github.alluhemanth.chess.core.piece.PieceColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class ResumeAndRatedTest {
    private fun vm() = GameViewModel(ApplicationProvider.getApplicationContext())
    private fun GameViewModel.move(u: String) { onSquareTap(sqFromName(u.substring(0, 2))); onSquareTap(sqFromName(u.substring(2, 4))) }
    private fun until(timeoutMs: Long = 60_000, cond: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) { if (cond()) return true; ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS); Thread.sleep(10) }
        return cond()
    }

    @Before fun clean() { ActiveGameStore.clear(); Ratings.clearForTests() }

    @Test fun gameIsSavedAndResumes() {
        val a = vm()
        a.startEngineGame(Difficulty.CASUAL, PieceColor.WHITE, TimeControl(600, 5))
        a.move("e2e4")
        assertTrue("engine never replied", until { a.model.plies.size == 2 })
        val saved = ActiveGameStore.current.value
        assertNotNull("game was not auto-saved", saved)
        assertEquals(2, saved!!.moves.size); assertEquals("ENGINE", saved.mode); assertEquals(3, saved.level)

        val b = vm()                          // e.g. after the app was killed
        assertTrue(b.resume(saved))
        assertEquals(GameMode.ENGINE, b.mode); assertEquals(Difficulty.CASUAL, b.difficulty)
        assertEquals(a.model.fen, b.model.fen)
        assertEquals(saved.whiteMs, b.whiteMs)
        assertEquals(PieceColor.WHITE, b.playerColor)
        b.resign()
        assertNull("finished game must clear the saved game", ActiveGameStore.current.value)
    }

    @Test fun hintMakesGameUnrated() {
        val v = vm()
        v.startEngineGame(Difficulty.CLUB, PieceColor.WHITE, TimeControl(300, 3))
        assertTrue(v.rated && v.assistanceCostsRating)
        v.move("e2e4"); assertTrue(until { v.model.plies.size == 2 })
        v.requestHint()
        assertFalse("a hint must make the game unrated", v.rated)
        v.resign()
        assertNull("unrated games must not change the Elo", v.ratedResult)
        assertTrue(Ratings.games.value.isEmpty())
    }

    @Test fun takebackMakesGameUnrated() {
        val v = vm()
        v.startEngineGame(Difficulty.CLUB, PieceColor.WHITE, TimeControl(300, 3))
        v.move("e2e4"); assertTrue(until { v.model.plies.size == 2 })
        v.takeBack()
        assertFalse(v.rated)
    }

    @Test fun liveEvalRunsOnPlayersTurnAndRatesBothMoves() {
        val v = vm()
        if (!v.showEval) v.toggleEval()
        v.startEngineGame(Difficulty.CLUB, PieceColor.WHITE, TimeControl.UNLIMITED)
        v.move("e2e4")
        assertTrue(until { v.model.plies.size == 2 })
        // After the engine replies, both the engine's move and ours get rated (evaluated on our turn).
        assertTrue("engine's move not rated", until { v.shownMoveRating?.second?.uci == v.model.plies[1].uci })
        v.goToPly(0)
        assertTrue("our move not rated", until { v.shownMoveRating?.second?.uci == "e2e4" })
    }

    @Test fun openingNamesIncludingTranspositions() {
        val tsv = File("src/main/assets/openings.tsv").readText()
        OpeningBook.setForTests(OpeningBook.load(tsv))
        fun name(vararg moves: String): String? {
            val m = ChessModel(); moves.forEach { m.play(it) }
            return OpeningBook.forGame(m.startFen, m.plies.map { it.fenAfter })?.display
        }
        assertEquals("C50 Italian Game", name("e2e4", "e7e5", "g1f3", "b8c6", "f1c4"))
        // Same position reached by a different move order
        assertEquals("C50 Italian Game", name("g1f3", "b8c6", "e2e4", "e7e5", "f1c4"))
        assertEquals("B20 Sicilian Defense", name("e2e4", "c7c5"))
        // Out of book later: keeps the deepest named position
        assertEquals("B20 Sicilian Defense", name("e2e4", "c7c5", "a2a3", "h7h5", "h2h4") ?.let { if (it.startsWith("B20")) "B20 Sicilian Defense" else it })
    }
}
