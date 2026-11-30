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

/** Drives the real navigation (AppRoot): every bottom tab, the Play tab's entries, and starting a game. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// Tall screen so everything is on-screen without scrolling (scroll actions wait for idle).
@Config(qualifiers = "w411dp-h2600dp-xxhdpi", application = VChessApp::class)
class NavigationFlowTest {
    @get:Rule val rule = createComposeRule()

    private fun frames(ms: Long = 1000) = rule.mainClock.advanceTimeBy(ms)
    private fun has(text: String) = rule.onAllNodesWithText(text, substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty()
    private fun tap(text: String) { println("TAP $text"); rule.onAllNodesWithText(text)[0].performClick(); frames() }
    private fun tab(label: String) { println("TAB $label"); rule.onAllNodesWithContentDescription(label, useUnmergedTree = true)[0].performClick(); frames() }
    private fun back() { rule.onAllNodesWithContentDescription("Back")[0].performClick(); frames() }

    private fun start() {
        rule.mainClock.autoAdvance = false
        rule.setContent { VChessTheme("dark") { AppRoot() } }
        frames(2000)
        assertTrue("Play tab not shown", has("Play vs Computer"))
    }

    @Test fun bottomTabsAndPlayEntries() {
        start()
        listOf("Puzzles" to "Streak", "Openings" to "Explained guides", "Stats" to "Statistics", "Learn" to "How to play", "Profile" to "Appearance", "Play" to "Play vs Computer").forEach { (t, expect) ->
            tab(t); assertTrue("tab $t did not show '$expect'", has(expect)); println("  OK -> $expect")
        }
        tap("Play Online"); assertTrue(has("Join a room")); back(); assertTrue(has("Play vs Computer"))
        tap("Review games"); assertTrue(has("Analyze a PGN")); back(); assertTrue(has("Play vs Computer"))
        tab("Learn"); tap("The King"); assertTrue(has("moves one square in any direction")); back(); assertTrue(has("How to play"))
    }

    @Test fun startEngineGameFromSetupSheet() {
        start()
        tap("Play vs Computer")
        assertTrue("setup sheet not shown", has("Start game"))
        tap("Start game")
        frames(3000)
        assertTrue("game screen did not open", has("Resign"))
        assertTrue("Moves/Analysis/Info panel missing", has("Analysis") && has("Info"))
    }
}
