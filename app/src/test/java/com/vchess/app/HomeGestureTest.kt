package com.vchess.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.vchess.app.ui.theme.VChessTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Home-screen gestures on a typical phone-sized screen (content taller than the screen). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h780dp-xxhdpi", application = VChessApp::class)
class HomeGestureTest {
    @get:Rule val rule = createComposeRule()
    private fun frames(ms: Long = 1000) = rule.mainClock.advanceTimeBy(ms)
    private fun start() {
        rule.mainClock.autoAdvance = false
        rule.setContent { VChessTheme { AppRoot() } }
        frames(2000)
    }

    /** v1.0.0 bug: the decorative hero board consumed swipes, so the home screen would not scroll. */
    @Test fun swipeOnHeroBoardScrollsHome() {
        start()
        val before = rule.onAllNodesWithText("Play vs Computer")[0].fetchSemanticsNode().boundsInRoot.top
        // Swipe up starting on the hero board (it sits just above the caption).
        val caption = rule.onAllNodesWithText("Paris Opera", substring = true)[0].fetchSemanticsNode().boundsInRoot
        rule.onRoot().performTouchInput {
            val x = width / 2f; val y = caption.top - 200f
            down(Offset(x, y)); repeat(10) { i -> moveTo(Offset(x, y - (i + 1) * 60f)); advanceEventTime(16) }; up()
        }
        frames(1500)
        val after = rule.onAllNodesWithText("Play vs Computer")[0].fetchSemanticsNode().boundsInRoot.top
        println("SWIPE card top before=$before after=$after")
        assertTrue("home did not scroll when swiping on the hero board (before=$before after=$after)", after < before - 100f)
    }

}
