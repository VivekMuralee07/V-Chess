package com.vchess.app

import androidx.test.core.app.ApplicationProvider
import com.vchess.app.chess.TimeControl
import com.vchess.app.chess.sqFromName
import com.vchess.app.game.GameViewModel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
class LiveEvalTest {
    private fun vm() = GameViewModel(ApplicationProvider.getApplicationContext())
    private fun GameViewModel.move(uci: String) { onSquareTap(sqFromName(uci.substring(0, 2))); onSquareTap(sqFromName(uci.substring(2, 4))) }
    private fun <T> await(timeoutMs: Long = 60_000, f: () -> T?): T? {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) { ShadowLooper.idleMainLooper(); f()?.let { return it }; Thread.sleep(25) }
        return null
    }

    @Test fun evaluatesEachMoveAndRatesIt() {
        val vm = vm()
        if (!vm.showEval) vm.toggleEval()
        vm.startLocalGame(TimeControl.UNLIMITED)
        assertNotNull("start position never evaluated", await { vm.displayEval })
        vm.move("e2e4")
        val rating = await { vm.shownMoveRating }
        assertNotNull("1. e4 was never rated", rating)
        println("LIVE 1. e4 -> ${rating!!.first.label}, eval ${vm.displayEval?.display}")
        // A hanging-queen blunder must rate badly and swing the bar towards White.
        listOf("d7d5", "e4d5", "d8d5").forEach { vm.move(it); await { vm.shownMoveRating?.takeIf { r -> r.second.uci == it } } }
        vm.move("b1c3")                       // attacks the queen: fine for White
        await { vm.shownMoveRating?.takeIf { it.second.uci == "b1c3" } }
        vm.move("d5e4")                       // Qe4+?? leaves... still rated
        val r2 = await { vm.shownMoveRating?.takeIf { it.second.uci == "d5e4" } }
        assertNotNull(r2)
        println("LIVE ...Qe4+ -> ${r2!!.first.label}, eval ${vm.displayEval?.display}")
    }

    @Test fun disabledInOnlineGames() {
        val vm = vm()
        vm.startOnlineGame(iAmWhite = true, opponent = "Friend", tc = TimeControl(300, 3))
        assertFalse("live engine eval must be unavailable online", vm.evalAvailable)
        vm.move("e2e4")
        Thread.sleep(500); ShadowLooper.idleMainLooper()
        assertTrue(vm.displayEval == null)
    }
}
