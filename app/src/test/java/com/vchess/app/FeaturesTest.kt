package com.vchess.app

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.vchess.app.chess.ChessModel
import com.vchess.app.chess.EditorPosition
import com.vchess.app.chess.START_FEN
import com.vchess.app.chess.sqFromName
import com.vchess.app.data.Backup
import com.vchess.app.data.Daily
import com.vchess.app.data.Endgames
import com.vchess.app.data.GameImport
import com.vchess.app.data.Prefs
import com.vchess.app.data.Repertoire
import com.vchess.app.data.SavedGames
import com.vchess.app.puzzles.PuzzleViewModel
import com.vchess.app.share.GifEncoder
import com.vchess.app.ui.board.BoardImage
import com.vchess.app.ui.board.BoardThemes
import com.vchess.app.ui.board.PieceThemes
import com.vchess.app.ui.board.squareDescription
import io.github.alluhemanth.chess.core.piece.Piece
import io.github.alluhemanth.chess.core.piece.PieceColor
import io.github.alluhemanth.chess.core.piece.PieceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FeaturesTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    // ---- Board editor ----
    @Test fun editorBuildsValidFenWithCastlingRights() {
        val p = EditorPosition.fromFen(START_FEN)!!
        assertEquals(START_FEN.split(" ").take(3), p.toFen().split(" ").take(3))
        assertNull(p.problem())
        // Moving the h1 rook away drops white's king-side right.
        val noRook = p.put(sqFromName("h1"), null)
        assertTrue(noRook.toFen().split(" ")[2].let { "K" !in it && "Q" in it })
    }

    @Test fun editorRejectsImpossiblePositions() {
        val empty = EditorPosition.EMPTY
        assertNotNull(empty.problem())                                   // no kings
        val kings = empty.put(sqFromName("e1"), "wK").put(sqFromName("e8"), "bK")
        assertNull(kings.problem())
        assertNotNull(kings.put(sqFromName("a8"), "wP").problem())        // pawn on the back rank
        val secondKing = kings.put(sqFromName("d4"), "wK")                // placing a king moves it
        assertEquals(1, secondKing.squares.count { it == "wK" })
        // Black in check with white to move is illegal.
        assertNotNull(kings.put(sqFromName("e2"), "bR").copy(whiteToMove = false).problem())
    }

    // ---- Endgame drills ----
    @Test fun everyDrillIsALegalPosition() {
        assertTrue(Endgames.drills.size >= 8)
        Endgames.drills.forEach { d ->
            assertTrue(d.id, ChessModel.isValidFen(d.fen))
            val m = ChessModel(d.fen)
            assertNull(d.id, m.outcome())
            assertTrue(d.goal in setOf("win", "draw"))
            assertEquals(d.playerWhite, m.sideToMove == PieceColor.WHITE)
        }
    }

    // ---- Repertoire spaced repetition ----
    @Test fun repertoireSchedulesReviews() {
        Repertoire.setForTests(emptyList())
        Repertoire.add("g:italian-giuoco-piano", "Italian", "white")
        val today = Repertoire.today()
        assertEquals(1, Repertoire.due.size)
        Repertoire.record("g:italian-giuoco-piano", 0, today)
        assertEquals(1, Repertoire.get("g:italian-giuoco-piano")!!.box)
        assertEquals(today + 1, Repertoire.get("g:italian-giuoco-piano")!!.due)
        assertTrue(Repertoire.due.isEmpty())
        Repertoire.record("g:italian-giuoco-piano", 0, today + 1)
        Repertoire.record("g:italian-giuoco-piano", 0, today + 4)
        assertEquals(3, Repertoire.get("g:italian-giuoco-piano")!!.box)
        Repertoire.record("g:italian-giuoco-piano", 2, today + 11)         // a mistake: back to box 1
        val e = Repertoire.get("g:italian-giuoco-piano")!!
        assertEquals(1, e.box); assertEquals(1, e.lapses); assertEquals(4, e.reviews)
        Repertoire.setForTests(emptyList())
    }

    // ---- Daily streak ----
    @Test fun dayStreakCountsConsecutiveDays() {
        Daily.resetForTests()
        val d = Daily.today()
        Daily.recordActivity(d - 3); Daily.recordActivity(d - 2); Daily.recordActivity(d - 2)
        assertEquals(2, Daily.streak)
        Daily.recordActivity(d)                       // a day was skipped
        assertEquals(1, Daily.streak); assertEquals(2, Daily.bestStreak)
        assertTrue(Daily.activeToday)
        assertTrue(Daily.recordRush(7)); assertFalse(Daily.recordRush(5)); assertEquals(7, Daily.rushBest)
        Daily.resetForTests()
    }

    @Test fun puzzleOfTheDayIsStablePerDay() {
        val a = Daily.puzzleOfTheDay(20_000); val b = Daily.puzzleOfTheDay(20_000)
        assertNotNull(a); assertEquals(a!!.id, b!!.id)
        val week = (20_000L until 20_007L).mapNotNull { Daily.puzzleOfTheDay(it)?.id }.toSet()
        assertTrue("puzzles should vary day to day", week.size >= 5)
    }

    // ---- Puzzle Rush ----
    @Test fun puzzleRushCountsStrikesAndEnds() {
        Daily.resetForTests()
        val vm = PuzzleViewModel(app)
        vm.startRush()
        assertNotNull(vm.rush); assertEquals(0, vm.rush!!.score)
        vm.endRush()
        assertTrue(vm.rush!!.over)
        vm.exitRush()
        assertNull(vm.rush)
    }

    // ---- Game import ----
    private val twoGames = """
        [Event "Rated blitz game"]
        [Site "https://lichess.org/abcd1234"]
        [UTCDate "2026.11.02"]
        [UTCTime "18:04:05"]
        [White "vivek"]
        [Black "magnus"]
        [Result "0-1"]
        [TimeControl "180+2"]
        [Termination "Normal"]

        1. e4 e5 2. Qh5 Nc6 3. Bc4 g6 4. Qf3 Nf6 0-1

        [Event "Live Chess"]
        [Site "Chess.com"]
        [Date "2026.11.01"]
        [White "hikaru"]
        [Black "Vivek"]
        [Result "1/2-1/2"]
        [TimeControl "600"]

        1. d4 {[%clk 0:09:58]} d5 {[%clk 0:09:57]} 2. c4 e6 1/2-1/2
    """.trimIndent()

    @Test fun importSplitsAndParsesPgns() {
        val pgns = GameImport.splitPgns(twoGames)
        assertEquals(2, pgns.size)
        val games = GameImport.toGames(pgns, "Vivek")
        assertEquals(2, games.size)
        assertEquals(true, games[0].playerIsWhite)
        assertEquals(false, games[1].playerIsWhite)
        assertEquals(8, games[0].moves.size)
        assertEquals(listOf("d2d4", "d7d5", "c2c4", "e7e6"), games[1].moves)
        assertEquals("3+2", games[0].timeControl)
        assertEquals("10+0", games[1].timeControl)
        assertTrue(games[0].reason.startsWith("Lichess"))
        assertTrue(games[0].date > games[1].date)
        // Importing twice does not duplicate games.
        val before = SavedGames.games.value.size
        assertEquals(2, SavedGames.addAll(games))
        assertEquals(0, SavedGames.addAll(GameImport.toGames(pgns, "Vivek")))
        assertEquals(before + 2, SavedGames.games.value.size)
    }

    // ---- Sharing ----
    @Test fun gifEncoderProducesAReadableAnimation() {
        val w = 16; val h = 8
        val red = IntArray(w * h) { 0xFFFF0000.toInt() }
        val mixed = IntArray(w * h) { if (it % w < 8) 0xFF0000FF.toInt() else 0xFF00FF00.toInt() }
        val out = ByteArrayOutputStream()
        val gif = GifEncoder(out, w, h, GifEncoder.palette(listOf(red, mixed)))
        gif.addFrame(red, 50); gif.addFrame(mixed, 50); gif.finish()
        val frames = GifTestDecoder.decode(out.toByteArray())
        assertEquals(2, frames.size)
        assertEquals(50, frames[1].delayCs)
        assertEquals(0x0000FF, frames[1].at(2, 3))
        assertEquals(0x00FF00, frames[1].at(12, 3))
        assertEquals(0xFF0000, frames[0].at(5, 5))
    }

    @Test fun gifEncoderHandlesLargeNoisyFrames() {
        // Enough distinct pixels to overflow the 4096-entry LZW table several times.
        val w = 200; val h = 150
        val rnd = java.util.Random(3)
        val pal = IntArray(256) { ((it * 0x010101) or (rnd.nextInt() and 0xFF0000)) and 0xFFFFFF }
        val frame = IntArray(w * h) { pal[rnd.nextInt(256)] or 0xFF000000.toInt() }
        val out = ByteArrayOutputStream()
        GifEncoder(out, w, h, GifEncoder.palette(listOf(frame))).apply { addFrame(frame, 10); finish() }
        val img = GifTestDecoder.decode(out.toByteArray()).single()
        assertEquals(w, img.width)
        var exact = 0
        for (i in 0 until w * h) if ((img.rgb[i] and 0xF8F8F8) == (frame[i] and 0xF8F8F8)) exact++
        assertTrue("decoded pixels should match ($exact)", exact > w * h * 0.9)
    }

    @Test fun boardImageRendersAPosition() {
        val bmp = BoardImage.render(BoardImage.squaresOf(START_FEN), 256, BoardThemes.of("contrast"), PieceThemes.of("flat"), caption = "test")
        assertEquals(256, bmp.width)
        assertTrue(bmp.height > 256)
        // a1 is a dark square of the high-contrast theme (bottom-left corner, away from the coordinates).
        val c = bmp.getPixel(2, 256 - 30)
        val r = (c shr 16) and 0xFF; val b = c and 0xFF
        assertTrue("a1 should be the dark blue square, was ${Integer.toHexString(c)}", b > 150 && r < 80)
        // h1 is light (white).
        assertTrue(bmp.getPixel(256 - 3, 256 - 30) and 0xFF > 220)
    }

    // ---- Accessibility ----
    @Test fun squaresHaveSpokenDescriptions() {
        assertEquals("e4, white knight, selected", squareDescription(sqFromName("e4"), Piece(PieceType.KNIGHT, PieceColor.WHITE), true, false, null, false))
        assertEquals("d5, empty, legal move", squareDescription(sqFromName("d5"), null, false, true, null, false))
        assertEquals("g8, black king, in check, last move",
            squareDescription(sqFromName("g8"), Piece(PieceType.KING, PieceColor.BLACK), false, false, 1 to sqFromName("g8"), true))
    }

    // ---- Backup ----
    @Test fun backupRoundTripsWithoutTheApiKey() {
        Prefs.update { it.copy(claudeApiKey = "sk-secret", playerName = "Backup Tester", boardTheme = "marble") }
        Daily.resetForTests(); Daily.recordActivity()
        val text = Backup.export(app)
        assertFalse(text.contains("sk-secret"))
        assertTrue(text.contains("Backup Tester"))
        // Change things, then restore.
        Prefs.update { it.copy(playerName = "Someone else", boardTheme = "walnut") }
        val s = Backup.restore(app, text)
        assertTrue(s.settings > 5)
        assertEquals("Backup Tester", Prefs.settings.value.playerName)
        assertEquals("marble", Prefs.settings.value.boardTheme)
        assertEquals("sk-secret", Prefs.settings.value.claudeApiKey)   // the device's own key is kept
        assertTrue(Daily.activeToday)
        try { Backup.restore(app, "{\"hello\":1}"); throw AssertionError("should reject") } catch (_: IllegalArgumentException) {}
    }
}
