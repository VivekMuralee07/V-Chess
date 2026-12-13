package com.vchess.app

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.vchess.app.analysis.AnalysisViewModel
import com.vchess.app.chess.TimeControl
import com.vchess.app.engine.Difficulty
import com.vchess.app.game.GameViewModel
import com.vchess.app.puzzles.PuzzleViewModel
import com.vchess.app.ui.screens.AnalysisScreen
import com.vchess.app.ui.screens.GameScreen
import com.vchess.app.ui.screens.OnlineScreen
import com.vchess.app.ui.screens.PuzzleScreen
import com.vchess.app.ui.screens.SettingsScreen
import com.vchess.app.ui.screens.TutorialScreen
import com.vchess.app.ui.screens.importPgn
import com.vchess.app.data.SavedGames
import com.vchess.app.ui.theme.VChessTheme
import io.github.alluhemanth.chess.core.piece.PieceColor
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders key screens to PNG (run with -Dshots=true / SHOTS=1). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-xxhdpi", application = VChessApp::class)
class ScreenshotTest {
    @get:Rule val rule = createComposeRule()
    private val out = System.getenv("SHOTS_DIR") ?: "build/shots"
    private val app get() = ApplicationProvider.getApplicationContext<VChessApp>()

    private fun shot(name: String, advanceMs: Long = 1500, theme: String = "dark", content: @androidx.compose.runtime.Composable () -> Unit) {
        assumeTrue(System.getenv("SHOTS") != null)
        rule.mainClock.autoAdvance = false
        awaitGraphics()
        rule.setContent { VChessTheme(theme) { content() } }
        rule.mainClock.advanceTimeBy(advanceMs)
        rule.onRoot().captureRoboImage("$out/$name.png")
    }

    /** Board textures and sprites render in the background; wait so screenshots show them. */
    private fun awaitGraphics() {
        val s = com.vchess.app.data.Prefs.settings.value
        val board = com.vchess.app.ui.board.BoardThemes.of(s.boardTheme)
        val needed = listOf(com.vchess.app.ui.board.PieceThemes.of(s.pieceTheme) to true, com.vchess.app.ui.board.PieceThemes.of(s.pieceTheme) to false,
            com.vchess.app.ui.board.PieceThemes.of("classic") to false, com.vchess.app.ui.board.PieceThemes.of("royal") to false)
        val end = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < end) {
            val ready = com.vchess.app.ui.board.BoardPainter.get(board) != null &&
                needed.all { (t, sh) -> com.vchess.app.ui.board.PieceSprites.CODES.all { com.vchess.app.ui.board.PieceSprites.get(it, t, sh) != null } }
            if (ready) return
            Thread.sleep(50)
        }
    }

    @Test fun home() {
        com.vchess.app.data.ActiveGameStore.save(com.vchess.app.data.ActiveGame("ENGINE", com.vchess.app.chess.START_FEN,
            listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "g8f6", "d2d3", "f8c5"), 420_000, 398_000,
            com.vchess.app.chess.TimeControl(600, 5), 5, true, "Player", "Vega", true, 0, 0L))
        com.vchess.app.data.QuickPlay.remember(com.vchess.app.data.QuickConfig("ENGINE", 5, com.vchess.app.chess.TimeControl(600, 5), "white"))
        com.vchess.app.data.QuickPlay.remember(com.vchess.app.data.QuickConfig("ENGINE", 7, com.vchess.app.chess.TimeControl(180, 2), "random"))
        shot("01_home", 3000) { com.vchess.app.AppRoot() }
    }
    @Test fun homeLight() = shot("01b_home_light", 3000, theme = "light") { com.vchess.app.AppRoot() }
    @Test fun homeColorful() = shot("01c_home_colorful", 3000, theme = "colorful") { com.vchess.app.AppRoot() }
    @Test fun profileColorful() = shot("10b_profile_colorful", theme = "colorful") { com.vchess.app.ui.screens.ProfileScreen({}, {}) }
    @Test fun openingsColorful() { loadOpenings(); shot("12b_openings_colorful", 2500, theme = "colorful") { com.vchess.app.ui.screens.OpeningsScreen(open = {}) } }
    @Test fun gameColorful() {
        val vm = GameViewModel(app)
        vm.startEngineGame(com.vchess.app.engine.Difficulty.of(5), io.github.alluhemanth.chess.core.piece.PieceColor.WHITE, TimeControl(600, 5))
        vm.onSquareTap(com.vchess.app.chess.sqFromName("e2")); vm.onSquareTap(com.vchess.app.chess.sqFromName("e4"))
        idle(4000)
        shot("03c_game_colorful", 2500, theme = "colorful") { GameScreen(vm, {}, {}) }
    }
    @Test fun profile() = shot("10_profile") { com.vchess.app.ui.screens.ProfileScreen({}, {}) }
    @Test fun learn() = shot("11_learn", theme = "light") { com.vchess.app.ui.screens.LearnScreen({}, {}) }
    @Test fun game() {
        val vm = GameViewModel(app)
        vm.startLocalGame(TimeControl(300, 3))
        listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1c4", "g8f6", "f3g5", "d7d5", "e4d5").forEach { uci ->
            val from = com.vchess.app.chess.sqFromName(uci.substring(0, 2)); val to = com.vchess.app.chess.sqFromName(uci.substring(2, 4))
            vm.onSquareTap(from); vm.onSquareTap(to)
        }
        if (!vm.showEval) vm.toggleEval()
        val end = System.currentTimeMillis() + 60_000
        while (vm.shownMoveRating?.second?.uci != "e4d5" && System.currentTimeMillis() < end) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(25)
        }
        com.vchess.app.chess.OpeningBook.setForTests(com.vchess.app.chess.OpeningBook.load(java.io.File("src/main/assets/openings.tsv").readText()))
        vm.onSquareTap(com.vchess.app.chess.sqFromName("c6"))
        shot("03_game", 2500) { GameScreen(vm, {}, {}) }
    }
    @Test @Config(qualifiers = "w891dp-h411dp-xxhdpi") fun gameLandscape() {
        val vm = GameViewModel(app)
        vm.startEngineGame(com.vchess.app.engine.Difficulty.of(6), io.github.alluhemanth.chess.core.piece.PieceColor.WHITE, TimeControl(600, 5))
        listOf("e2e4").forEach { uci -> vm.onSquareTap(com.vchess.app.chess.sqFromName(uci.substring(0, 2))); vm.onSquareTap(com.vchess.app.chess.sqFromName(uci.substring(2, 4))) }
        val end = System.currentTimeMillis() + 60_000
        while (vm.model.plies.size < 2 && System.currentTimeMillis() < end) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(25) }
        shot("03b_game_landscape", 2500, theme = "light") { GameScreen(vm, {}, {}) }
    }
    private fun loadOpenings() {
        val tsv = java.io.File("src/main/assets/openings.tsv").readText()
        com.vchess.app.chess.OpeningBook.setForTests(com.vchess.app.chess.OpeningBook.load(tsv))
        com.vchess.app.chess.OpeningLibrary.setForTests(com.vchess.app.chess.OpeningLibrary.parse(java.io.File("src/main/assets/openings_explained.json").readText()),
            com.vchess.app.chess.OpeningBook.parseLines(tsv))
    }
    private fun idle(ms: Long) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { org.robolectric.shadows.ShadowLooper.idleMainLooper(50, java.util.concurrent.TimeUnit.MILLISECONDS); Thread.sleep(10) } }
    @Test fun openingsTab() { loadOpenings(); shot("12_openings", 2500) { com.vchess.app.ui.screens.OpeningsScreen(open = {}) } }
    @Test fun openingStudy() {
        loadOpenings()
        val vm = com.vchess.app.openings.OpeningStudyViewModel(app)
        vm.load("g:sicilian-najdorf"); vm.toEnd(); vm.flipped = true; idle(5000)
        shot("13_opening_study", 2500) { com.vchess.app.ui.screens.OpeningStudyScreen(vm, "g:sicilian-najdorf", {}, {}) }
    }
    @Test fun openingPractice() {
        loadOpenings()
        val vm = com.vchess.app.openings.OpeningStudyViewModel(app)
        vm.load("g:italian-giuoco-piano"); vm.switchMode(com.vchess.app.openings.StudyMode.PRACTICE); idle(1500)
        vm.onSquareTap(com.vchess.app.chess.sqFromName("e2")); vm.onSquareTap(com.vchess.app.chess.sqFromName("e4")); idle(1500)
        shot("14_opening_practice", 1500, theme = "light") { com.vchess.app.ui.screens.OpeningStudyScreen(vm, "g:italian-giuoco-piano", {}, {}) }
    }
    @Test fun puzzleRush() {
        val vm = PuzzleViewModel(app)
        vm.startRush(); idle(1500)
        shot("15_puzzle_rush", 1500) { PuzzleScreen(vm) {} }
    }
    @Test fun boardEditor() = shot("16_board_editor") { com.vchess.app.ui.screens.BoardEditorScreen({}, {}, { _, _ -> }) }
    @Test fun importGames() = shot("17_import", theme = "light") { com.vchess.app.ui.screens.ImportScreen({}, {}) }
    @Test fun spectate() {
        com.vchess.app.online.OnlineSession.spectate.value = com.vchess.app.online.SpectateState("ABC123", "Magnus", "Hikaru",
            TimeControl(180, 2), listOf("e2e4", "c7c5", "g1f3", "d7d6", "d2d4", "c5d4", "f3d4", "g8f6"), synced = true,
            whiteMs = 171_000, blackMs = 165_000, clockAt = System.currentTimeMillis())
        shot("18_spectate", 1500) { com.vchess.app.ui.screens.SpectateScreen {} }
        com.vchess.app.online.OnlineSession.spectate.value = null
    }
    @Config(qualifiers = "w411dp-h2000dp-xxhdpi")
    @Test fun learnEndgames() = shot("19_learn_endgames", theme = "colorful") { com.vchess.app.ui.screens.LearnScreen({}, {}) }
    @Test fun highContrastGame() {
        com.vchess.app.data.Prefs.update { it.copy(boardTheme = "contrast", pieceTheme = "flat", textScale = 1.3f) }
        try {
            val vm = GameViewModel(app)
            vm.startLocalGame(TimeControl(300, 3))
            vm.onSquareTap(com.vchess.app.chess.sqFromName("e2"))
            shot("20_high_contrast", 2000) {
                val base = androidx.compose.ui.platform.LocalDensity.current
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalDensity provides
                    androidx.compose.ui.unit.Density(base.density, base.fontScale * 1.3f)) { GameScreen(vm, {}, {}) }
            }
        } finally { com.vchess.app.data.Prefs.update { it.copy(boardTheme = "walnut", pieceTheme = "chessnut", textScale = 1f) } }
    }
    @Test fun tutorial() = shot("04_tutorial") { TutorialScreen {} }
    @Test fun puzzles() = shot("05_puzzles", 3000) { PuzzleScreen(PuzzleViewModel(app)) {} }
    @Test fun online() = shot("06_online") { OnlineScreen({}, {}) }
    @Test fun settings() = shot("07_settings") { SettingsScreen {} }
    @Config(qualifiers = "w411dp-h4200dp-xxhdpi")
    @Test fun settingsFull() = shot("07b_settings_full", theme = "light") { SettingsScreen {} }
    @Config(qualifiers = "w411dp-h3000dp-xxhdpi")
    @Test fun stats() {
        com.vchess.app.data.Ratings.clearForTests()
        val r = java.util.Random(7)
        val plan = listOf(4 to com.vchess.app.chess.GameFormat.BLITZ, 5 to com.vchess.app.chess.GameFormat.BLITZ, 5 to com.vchess.app.chess.GameFormat.RAPID)
        repeat(36) { i ->
            val (lv, f) = plan[if (i < 10) 0 else if (i % 3 == 0) 2 else 1]
            val score = when (r.nextInt(10)) { in 0..4 -> 1.0; 5 -> 0.5; else -> 0.0 }
            com.vchess.app.data.Ratings.record(i.toLong(), 1_700_000_000_000L + i * 3_600_000L, lv, f, score, i % 2 == 0, 40 + r.nextInt(60), "Checkmate")
        }
        shot("09_stats", 2500) { com.vchess.app.ui.screens.StatsScreen {} }
    }

    @Config(qualifiers = "w411dp-h2300dp-xxhdpi")
    @Test fun analysis() {
        val g = importPgn("1. e4 e5 2. Nf3 d6 3. d4 Bg4 4. dxe5 Bxf3 5. Qxf3 dxe5 6. Bc4 Nf6 7. Qb3 Qe7 8. Nc3 c6 9. Bg5 b5 10. Nxb5 cxb5 11. Bxb5+ Nbd7 12. O-O-O Rd8 13. Rxd7 Rxd7 14. Rd1 Qe6 15. Bxd7+ Nxd7 16. Qb8+ Nxb8 17. Rd8# 1-0")!!
        SavedGames.add(g)
        val vm = AnalysisViewModel(app)
        vm.load(g.id)
        val start = System.currentTimeMillis()
        while (vm.review == null && System.currentTimeMillis() - start < 240_000) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(200)
        }
        vm.goTo(24)
        vm.askCoach()
        while (vm.coachLoading && System.currentTimeMillis() - start < 260_000) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(100) }
        shot("08_analysis", 2500) {
            AnalysisScreen(vm, g.id) {}
        }
    }
}
