package com.vchess.app

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import com.vchess.app.ui.theme.VChessTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Drives the real navigation graph (AppRoot) the way a user does: tap each home option, then Back. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// Tall screen so every option is on-screen without scrolling (scroll actions wait for idle,
// which never comes with the app's endless background animations and a paused clock).
@Config(qualifiers = "w411dp-h2600dp-xxhdpi", application = VChessApp::class)
class NavigationFlowTest {
    @get:Rule val rule = createComposeRule()

    private fun frames(ms: Long = 1000) = rule.mainClock.advanceTimeBy(ms)
    private fun has(text: String) = rule.onAllNodesWithText(text, substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty()
    private fun tap(text: String) { println("TAP $text"); rule.onAllNodesWithText(text)[0].performClick(); frames() }
    private fun back() { rule.onAllNodesWithContentDescription("Back")[0].performClick(); frames() }

    private fun start() {
        rule.mainClock.autoAdvance = false
        rule.setContent { VChessTheme { AppRoot() } }
        frames(2000)
        assertTrue("home not shown", has("Play vs Computer"))
    }

    @Test fun everyHomeOptionOpens() {
        start()
        val cases = listOf("Play vs Computer" to "Difficulty", "Play Online" to "Join a room", "Pass & Play" to "Two players on one device",
            "Puzzles" to "Streak", "Review & Analyze" to "Analyze a PGN", "Learn the Rules" to "Welcome to Chess")
        for ((card, expect) in cases) {
            tap(card)
            assertTrue("Tapping '$card' did not show '$expect'", has(expect))
            println("  OK -> $expect")
            back()
            assertTrue("Back from '$card' did not return home", has("Play vs Computer"))
        }
    }

    @Test fun startEngineGame() {
        start()
        tap("Play vs Computer")
        tap("Start Game")
        frames(3000)
        assertTrue("game screen did not open", has("Resign"))
    }
}
