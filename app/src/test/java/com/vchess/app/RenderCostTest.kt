package com.vchess.app

import com.vchess.app.ui.board.BoardPainter
import com.vchess.app.ui.board.BoardThemes
import com.vchess.app.ui.board.PieceSprites
import com.vchess.app.ui.board.PieceThemes
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * Regression test for the v1.0.0 freeze: board textures and piece sprites used to be rendered
 * synchronously on the UI thread for every display size. get() must return immediately and the
 * asset must be produced in the background.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RenderCostTest {
    private fun <T> awaitNotNull(timeoutMs: Long = 30_000, f: () -> T?): T {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) { f()?.let { return it }; Thread.sleep(20) }
        error("asset not ready within $timeoutMs ms")
    }

    @Test fun assetsRenderInBackgroundNotOnCaller() {
        val theme = BoardThemes.of("teak"); val pieces = PieceThemes.of("crystal")
        val t0 = System.nanoTime()
        BoardPainter.get(theme)
        PieceSprites.CODES.forEach { PieceSprites.get(it, pieces) }
        val callerMs = (System.nanoTime() - t0) / 1_000_000
        println("COST caller time for get(): $callerMs ms")
        assertTrue("get() blocked the caller for $callerMs ms", callerMs < 50)

        val t1 = System.nanoTime()
        assertNotNull(awaitNotNull { BoardPainter.get(theme) })
        PieceSprites.CODES.forEach { c -> assertNotNull(awaitNotNull { PieceSprites.get(c, pieces) }) }
        println("COST background render finished after ${(System.nanoTime() - t1) / 1_000_000} ms")
        assertTrue(BoardPainter.version > 0 && PieceSprites.version > 0)
    }
}
