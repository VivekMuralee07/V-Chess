package com.vchess.app

import androidx.test.core.app.ApplicationProvider
import com.vchess.app.chess.GameFormat
import com.vchess.app.chess.TimeControl
import com.vchess.app.chess.sqFromName
import com.vchess.app.data.Ratings
import com.vchess.app.data.SavedGame
import com.vchess.app.engine.Difficulty
import com.vchess.app.game.GameViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
class RatingsTest {
    @Before fun clean() = Ratings.clearForTests()

    private fun rec(level: Int, f: GameFormat, score: Double) =
        Ratings.record(System.nanoTime(), System.currentTimeMillis(), level, f, score, true, 40, "test")

    @Test fun eloMath() {
        // 1200 vs level 5 (1600): expected 0.091 -> a win gains 40*(1-0.091) = +36, a loss costs 40*0.091 = -4
        val win = rec(5, GameFormat.BLITZ, 1.0)
        assertEquals(1200, win.ratingBefore); assertEquals(1236, win.ratingAfter)
        val loss = rec(5, GameFormat.BLITZ, 0.0)
        assertEquals(1236, loss.ratingBefore); assertTrue("loss vs stronger costs little: ${loss.delta}", loss.delta in -6..-3)
        // Beating a much weaker level gains little; losing to it costs a lot.
        val easyWin = rec(1, GameFormat.BLITZ, 1.0); assertTrue(easyWin.delta in 0..2)
        val easyLoss = rec(1, GameFormat.BLITZ, 0.0); assertTrue(easyLoss.delta <= -36)
        // Draw vs equal-ish opponent ~ 0
        val d = rec(4, GameFormat.RAPID, 0.5); assertTrue(d.delta in 0..12)
    }

    @Test fun ratingsAreSeparatePerLevelAndFormat() {
        rec(5, GameFormat.BLITZ, 1.0)
        assertEquals(1236, Ratings.rating(5, GameFormat.BLITZ))
        assertEquals(Ratings.START, Ratings.rating(5, GameFormat.RAPID))
        assertEquals(Ratings.START, Ratings.rating(6, GameFormat.BLITZ))
        assertEquals(1, Ratings.gamesIn(5, GameFormat.BLITZ))
    }

    @Test fun kFactorShrinksAfterProvisionalPeriod() {
        assertEquals(40, Ratings.kFactor(0)); assertEquals(24, Ratings.kFactor(10)); assertEquals(16, Ratings.kFactor(30))
    }

    @Test fun parsesTimeControlLabels() {
        assertEquals(GameFormat.BULLET, Ratings.parseFormat(TimeControl(60, 0).label))
        assertEquals(GameFormat.BULLET, Ratings.parseFormat(TimeControl(30, 0).label))
        assertEquals(GameFormat.BLITZ, Ratings.parseFormat(TimeControl(300, 3).label))
        assertEquals(GameFormat.RAPID, Ratings.parseFormat(TimeControl(600, 5).label))
        assertEquals(GameFormat.CLASSICAL, Ratings.parseFormat(TimeControl(1800, 20).label))
        assertEquals(GameFormat.UNLIMITED, Ratings.parseFormat(TimeControl.UNLIMITED.label))
    }

    @Test fun backfillsFromSavedEngineGames() {
        val bot = Difficulty.INTERMEDIATE.let { "${it.emoji} ${it.title} (${it.elo})" }
        val saved = listOf(
            SavedGame(1, 1000, "engine", "Me", bot, "1-0", "Checkmate", "", listOf("e2e4", "e7e5", "d1h5"), "", "5 + 3", true),
            SavedGame(2, 2000, "engine", bot, "Me", "1-0", "Resignation", "", listOf("e2e4", "e7e5"), "", "5 + 3", false),
            SavedGame(3, 3000, "local", "White", "Black", "1-0", "Checkmate", "", listOf("e2e4", "e7e5"), "", "5 + 3", null),
        )
        val list = Ratings.backfill(saved)
        assertEquals(2, list.size)                       // the local game is not rated
        assertEquals(5, list[0].level); assertEquals(GameFormat.BLITZ.name, list[0].format)
        assertEquals(1236, list[0].ratingAfter)          // win as White
        assertEquals(1236, list[1].ratingBefore); assertTrue(list[1].delta < 0)  // loss as Black, chained
    }

    @Test fun finishedEngineGameAdjustsElo() {
        val vm = GameViewModel(ApplicationProvider.getApplicationContext())
        vm.startEngineGame(Difficulty.CLUB, PieceColor_WHITE, TimeControl(300, 3))
        vm.onSquareTap(sqFromName("e2")); vm.onSquareTap(sqFromName("e4"))
        val end = System.currentTimeMillis() + 60_000
        while (vm.model.plies.size < 2 && System.currentTimeMillis() < end) {
            ShadowLooper.idleMainLooper(50, java.util.concurrent.TimeUnit.MILLISECONDS); Thread.sleep(10)   // advance the clock: the engine reply waits on delay()
        }
        vm.resign()
        val r = vm.ratedResult
        assertNotNull("resigning a rated game must change the Elo", r)
        assertEquals(4, r!!.level); assertEquals(GameFormat.BLITZ.name, r.format)
        assertTrue(r.ratingAfter < Ratings.START)
        assertEquals(r.ratingAfter, Ratings.rating(4, GameFormat.BLITZ))
    }
}

private val PieceColor_WHITE = io.github.alluhemanth.chess.core.piece.PieceColor.WHITE
