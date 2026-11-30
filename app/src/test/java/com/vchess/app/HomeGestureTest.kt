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

/** The decorative "game of the day" board must not swallow swipes: the Play tab still scrolls. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h760dp-xxhdpi", application = VChessApp::class)
class HomeGestureTest {
    @get:Rule val rule = createComposeRule()
    private fun frames(ms: Long = 1000) = rule.mainClock.advanceTimeBy(ms)
    private fun top(text: String) = rule.onAllNodesWithText(text)[0].fetchSemanticsNode().positionInRoot.y

    @Test fun swipeOnDecorativeBoardScrolls() {
        rule.mainClock.autoAdvance = false
        rule.setContent { VChessTheme("dark") { AppRoot() } }
        frames(2000)
        val rootH = rule.onRoot().fetchSemanticsNode().boundsInRoot.height
        // Reveal the game-of-the-day card first (swipe on plain content).
        rule.onRoot().performTouchInput { val x = width / 2f; val y = height * 0.6f; down(Offset(x, y)); repeat(8) { moveTo(Offset(x, y - (it + 1) * 50f)); advanceEventTime(16) }; up() }
        frames(1500)
        val caption = rule.onAllNodesWithText("The Opera Game")[0].fetchSemanticsNode().boundsInRoot
        assertTrue("game of the day not visible (top=${caption.top}, root=$rootH)", caption.top < rootH - 50)
        val before = top("Play vs Computer")
        // Now swipe DOWN starting ON the decorative board (left of the caption); the page should scroll back up.
        rule.onRoot().performTouchInput {
            val x = 60f * density; val y = caption.center.y
            down(Offset(x, y)); repeat(8) { moveTo(Offset(x, y + (it + 1) * 40f)); advanceEventTime(16) }; up()
        }
        frames(1500)
        val after = top("Play vs Computer")
        println("SWIPE before=$before after=$after")
        assertTrue("page did not scroll when swiping on the decorative board (before=$before after=$after)", after > before + 20f)
    }
}
