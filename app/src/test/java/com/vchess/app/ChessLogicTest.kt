package com.vchess.app

import com.vchess.app.chess.ChessModel
import com.vchess.app.chess.EndReason
import com.vchess.app.chess.GameFormat
import com.vchess.app.chess.TimeControl
import com.vchess.app.puzzles.Puzzle
import com.vchess.app.puzzles.PuzzleRepository
import com.vchess.app.ui.screens.importPgn
import com.vchess.app.ui.screens.lessons
import com.vchess.app.update.AppUpdater
import io.github.alluhemanth.chess.core.piece.PieceColor
import io.github.alluhemanth.chess.core.piece.PieceType
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChessLogicTest {
    private val opera = listOf("e2e4", "e7e5", "g1f3", "d7d6", "d2d4", "c8g4", "d4e5", "g4f3", "d1f3", "d6e5", "f1c4", "g8f6",
        "f3b3", "d8e7", "b1c3", "c7c6", "c1g5", "b7b5", "c3b5", "c6b5", "c4b5", "b8d7", "e1c1", "a8d8", "d1d7", "d8d7", "h1d1",
        "e7e6", "b5d7", "f6d7", "b3b8", "d7b8", "d1d8")

    @Test fun operaGameEndsInMate() {
        val m = ChessModel()
        opera.forEach { assertNotNull("illegal $it at ${m.fen}", m.play(it)) }
        val o = m.outcome()
        assertEquals(EndReason.CHECKMATE, o?.reason)
        assertEquals(PieceColor.WHITE, o?.winner)
        assertEquals("Rd8#", m.plies.last().san)
        assertEquals("O-O-O", m.plies[22].san)
        assertTrue(m.moveText().startsWith("1. e4 e5 2. Nf3 d6"))
    }

    @Test fun undoRestoresPosition() {
        val m = ChessModel()
        m.play("e2e4"); m.play("e7e5")
        val fen = m.fen
        m.play("g1f3"); m.undo()
        assertEquals(fen, m.fen)
    }

    @Test fun enPassantAndPromotion() {
        val m = ChessModel("k7/3p4/8/4P3/8/8/8/K7 b - - 0 1")
        assertNotNull(m.play("d7d5"))
        val ep = m.play("e5d6")
        assertNotNull(ep); assertTrue(ep!!.move.isEnPassantCapture); assertEquals(PieceType.PAWN, ep.captured?.pieceType)
        val p = ChessModel("k7/4P3/8/8/8/8/8/K7 w - - 0 1")
        assertEquals(4, p.legalMoves().count { it.promotionPieceType != null })
        assertEquals("e8=Q+", p.play("e7e8q")!!.san)
    }

    @Test fun drawsDetected() {
        assertEquals(EndReason.STALEMATE, ChessModel("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1").outcome()?.reason)
        assertEquals(EndReason.INSUFFICIENT, ChessModel("7k/8/8/8/8/8/8/K7 w - - 0 1").outcome()?.reason)
        val r = ChessModel()
        repeat(2) { listOf("g1f3", "g8f6", "f3g1", "f6g8").forEach { r.play(it) } }
        assertEquals(EndReason.REPETITION, r.outcome()?.reason)
        assertFalse(ChessModel("7k/8/8/8/8/8/8/KB6 w - - 0 1").hasMatingMaterial(PieceColor.WHITE))
    }

    @Test fun sanParsingAndPgnImport() {
        val g = importPgn("[White \"A\"]\n[Black \"B\"]\n1. e4 {comment} e5 2. Nf3 Nc6 3. Bb5 a6 1-0")
        assertNotNull(g)
        assertEquals(listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1b5", "a7a6"), g!!.moves)
        assertNull(importPgn("1. e5 e4"))
    }

    @Test fun timeControlFormats() {
        assertEquals(GameFormat.BULLET, TimeControl(60, 0).format)
        assertEquals(GameFormat.BULLET, TimeControl(120, 1).format)
        assertEquals(GameFormat.BLITZ, TimeControl(180, 2).format)
        assertEquals(GameFormat.BLITZ, TimeControl(300, 3).format)
        assertEquals(GameFormat.RAPID, TimeControl(600, 5).format)
        assertEquals(GameFormat.CLASSICAL, TimeControl(1800, 20).format)
        assertEquals("3 + 2", TimeControl(180, 2).label)
        TimeControl.presets.forEach { (f, list) -> list.forEach { assertEquals("$it", f, it.format) } }
    }

    @Test fun versionComparison() {
        assertTrue(AppUpdater.isNewer("1.0.1", "1.0.0"))
        assertTrue(AppUpdater.isNewer("1.10.0", "1.9.9"))
        assertFalse(AppUpdater.isNewer("1.0.0", "1.0.0"))
        assertFalse(AppUpdater.isNewer("0.9", "1.0.0"))
    }

    @Test fun tutorialDemosAreLegal() {
        lessons.forEach { l ->
            val m = ChessModel(l.fen)
            l.showMovesFrom.forEach { sq -> assertTrue("${l.title}: no moves from $sq", m.legalTargets(com.vchess.app.chess.sqFromName(sq)).isNotEmpty()) }
            l.demo.forEach { assertNotNull("${l.title}: illegal demo move $it", m.play(it)) }
        }
        val mate = lessons.first { it.title.startsWith("Check") }
        val m = ChessModel(mate.fen); mate.demo.forEach { m.play(it) }
        assertEquals(EndReason.CHECKMATE, m.outcome()?.reason)
    }

    @Test fun bundledPuzzlesAreSolvable() {
        val text = javaClass.classLoader!!.getResource("puzzles.json")!!.readText()
        val puzzles = Json.decodeFromString(ListSerializer(Puzzle.serializer()), text)
        assertTrue(puzzles.size > 500)
        puzzles.forEach { p ->
            val m = ChessModel(p.fen)
            p.moveList.forEach { mv -> assertNotNull("puzzle ${p.id}: illegal $mv", m.play(mv)) }
        }
    }

    @Test fun puzzleImportFormats() {
        val csv = "PuzzleId,FEN,Moves,Rating,RatingDeviation,Popularity,NbPlays,Themes,GameUrl,OpeningTags\n" +
            "0000D,5rk1/1p3ppp/pq3b2/8/8/1P1Q1N2/P4PPP/3R2K1 w - - 2 27,d3d6 f8d8 d6d8 f6d8,1429,73,96,26521,advantage endgame short,https://lichess.org/F8M8OS71#52,"
        val a = PuzzleRepository.parseText(csv)
        assertEquals(1, a.size); assertEquals(1429, a[0].rating)
        val simple = PuzzleRepository.parseText("6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1;a1a8")
        assertEquals("--", simple[0].moveList.first())
    }
}
