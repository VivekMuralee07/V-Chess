package com.vchess.app

import androidx.test.core.app.ApplicationProvider
import com.vchess.app.chess.ChessModel
import com.vchess.app.chess.OpeningBook
import com.vchess.app.chess.OpeningLibrary
import com.vchess.app.chess.pgnSans
import com.vchess.app.chess.sqFromName
import com.vchess.app.openings.OpeningStudyViewModel
import com.vchess.app.openings.StudyMode
import io.github.alluhemanth.chess.core.piece.PieceColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class OpeningLibraryTest {
    private val guides by lazy { OpeningLibrary.parse(File("src/main/assets/openings_explained.json").readText()) }
    private val tsv by lazy { File("src/main/assets/openings.tsv").readText() }

    @Before fun setUp() {
        OpeningBook.setForTests(OpeningBook.load(tsv))
        OpeningLibrary.setForTests(guides, OpeningBook.parseLines(tsv))
    }

    @Test fun includesTheRepositoryOpenings() {
        listOf("sicilian-najdorf", "evans-gambit", "london-system").forEach { id ->
            val g = guides.first { it.id == id }
            assertTrue("$id should credit its source", g.source?.contains("Atlas") == true)
            assertTrue(g.keyIdeas.size == 4)
        }
        assertTrue("expected 30+ guides, got ${guides.size}", guides.size >= 30)
    }

    @Test fun everyGuideLineAndTrapIsLegalAndFullyAnnotated() {
        guides.forEach { g ->
            val uci = ChessModel.sanListToUci(g.sans)
            assertNotNull("illegal main line in ${g.id}: ${g.pgn}", uci)
            assertEquals("notes for ${g.id}", uci!!.size, g.notes.size)
            assertTrue("${g.id} lacks plans", g.whitePlans.isNotEmpty() && g.blackPlans.isNotEmpty())
            g.traps.forEach { t -> assertNotNull("illegal trap '${t.name}' in ${g.id}", ChessModel.sanListToUci(pgnSans(t.pgn))) }
            // The final position (or one on the way) is a named opening in the Lichess database.
            val m = ChessModel(); val names = uci.mapNotNull { m.play(it); OpeningBook.lookup(m.fen)?.name }
            assertTrue("${g.id} never reaches a named position", names.isNotEmpty())
            println("GUIDE ${g.id}: ${names.last()}")
        }
    }

    @Test fun catalogCoversEveryNamedLine() {
        val lines = OpeningLibrary.catalog
        assertEquals(3865, lines.size)
        lines.forEach { l -> val m = ChessModel(); l.uci.forEach { u -> assertNotNull("${l.name}: $u", m.play(u)) } }
        assertNotNull(OpeningLibrary.resolve("c:0"))
        val naj = lines.first { it.name.startsWith("Sicilian Defense: Najdorf Variation, English Attack") }
        assertEquals("sicilian-najdorf", OpeningLibrary.guideFor(naj.name)?.id)
    }

    private fun idle(ms: Long = 3000) { val end = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < end) { ShadowLooper.idleMainLooper(50, TimeUnit.MILLISECONDS); Thread.sleep(10) } }
    private fun OpeningStudyViewModel.tap(u: String) { onSquareTap(sqFromName(u.substring(0, 2))); onSquareTap(sqFromName(u.substring(2, 4))) }

    @Test fun studyModeStepsDeviatesAndReturns() {
        val vm = OpeningStudyViewModel(ApplicationProvider.getApplicationContext())
        vm.load("g:sicilian-najdorf")
        assertEquals(10, vm.book.size)
        repeat(3) { vm.forward() }
        assertEquals(3, vm.played.size); assertTrue(vm.onBook)
        assertNotNull(vm.noteFor(2))
        vm.tap("b8c6")                               // 2...Nc6 instead of 2...d6
        assertFalse(vm.onBook); assertEquals(3, vm.bookPly)
        vm.backToBook(); assertTrue(vm.onBook); assertEquals(3, vm.played.size)
        vm.toEnd(); assertEquals(10, vm.played.size)
        idle(4000)
        assertTrue("line evals missing", vm.lineEvals.count { it != null } > 3)
    }

    @Test fun practiceAsBlackCountsMistakesAndMasters() {
        OpeningLibrary.init(ApplicationProvider.getApplicationContext())
        OpeningLibrary.setForTests(guides, OpeningBook.parseLines(tsv))
        val vm = OpeningStudyViewModel(ApplicationProvider.getApplicationContext())
        vm.load("g:sicilian-najdorf")
        vm.switchMode(StudyMode.PRACTICE)
        vm.startPractice(PieceColor.BLACK)
        idle(1200)
        assertEquals(1, vm.played.size)               // book played 1. e4
        vm.tap("e7e5")                                // wrong: book is ...c5
        assertEquals(1, vm.mistakes)
        idle(3500)
        assertEquals("wrong move should be taken back", 1, vm.played.size)
        vm.startPractice(PieceColor.BLACK)
        idle(1200)
        val book = vm.book
        var guard = 0
        while (!vm.completed && guard++ < 20) {
            val u = book[vm.played.size]; vm.tap(u); idle(1200)
        }
        assertTrue(vm.completed); assertEquals(0, vm.mistakes)
        assertTrue("sicilian-najdorf" in OpeningLibrary.mastered)
    }

    @Test fun offlineAiReviewUsesGuideAndEngine() {
        val vm = OpeningStudyViewModel(ApplicationProvider.getApplicationContext())
        vm.load("g:london-system")
        vm.toEnd(); idle(2500)
        vm.requestAiReview(); idle(2500)
        val text = vm.aiText
        assertNotNull(text)
        assertTrue(text!!.contains("## Big picture") && text.contains("Stockfish") && text.contains("Plans for White"))
    }
}
