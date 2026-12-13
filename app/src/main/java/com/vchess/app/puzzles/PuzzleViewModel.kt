package com.vchess.app.puzzles

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vchess.app.audio.Sfx
import com.vchess.app.audio.SoundFx
import com.vchess.app.chess.ChessModel
import com.vchess.app.chess.sqFromName
import com.vchess.app.chess.sqIndex
import com.vchess.app.data.Daily
import com.vchess.app.data.Prefs
import com.vchess.app.ui.board.BurstEvent
import com.vchess.app.ui.board.SquareMark
import io.github.alluhemanth.chess.core.piece.PieceColor
import io.github.alluhemanth.chess.core.piece.PieceType
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.pow
import kotlin.math.roundToInt

enum class PuzzleState { LOADING, PLAYING, CORRECT_STEP, WRONG, SOLVED, FAILED_SOLVED, EMPTY }

/** Puzzle Rush: solve as many puzzles as possible in [RUSH_MS]; three mistakes end the run. */
data class Rush(val score: Int = 0, val strikes: Int = 0, val remainingMs: Long = RUSH_MS, val over: Boolean = false, val newBest: Boolean = false)
const val RUSH_MS = 180_000L
const val RUSH_STRIKES = 3

class PuzzleViewModel(app: Application) : AndroidViewModel(app) {
    var puzzle by mutableStateOf<Puzzle?>(null); private set
    var model by mutableStateOf(ChessModel()); private set
    var version by mutableStateOf(0); private set
    var state by mutableStateOf(PuzzleState.LOADING); private set
    var solverColor by mutableStateOf(PieceColor.WHITE); private set
    var selected by mutableStateOf<Int?>(null); private set
    var targets by mutableStateOf<List<Int>>(emptyList()); private set
    var marks by mutableStateOf<List<SquareMark>>(emptyList()); private set
    var shakeKey by mutableStateOf(0); private set
    var burst by mutableStateOf<BurstEvent?>(null); private set
    var ratingDelta by mutableStateOf<Int?>(null); private set
    var theme by mutableStateOf("all")
    var message by mutableStateOf(""); private set
    var promotionPending by mutableStateOf<Pair<Int, Int>?>(null); private set
    var solvedKey by mutableStateOf(0); private set

    var rush by mutableStateOf<Rush?>(null); private set
    private var rushJob: Job? = null
    private val rushSeen = mutableSetOf<String>()

    private var solution: List<String> = emptyList()
    private var step = 0
    private var failed = false
    private var job: Job? = null

    init { next() }

    fun next() {
        if (rush != null) { exitRush(); return }
        val p = PuzzleRepository.next(theme, Prefs.stats.value.puzzleRating, setOfNotNull(puzzle?.id))
        if (p == null) { state = PuzzleState.EMPTY; return }
        load(p)
    }

    fun loadDaily() = viewModelScope.launch {
        exitRush(load = false)
        state = PuzzleState.LOADING; message = "Fetching today's puzzle from Lichess…"
        val p = PuzzleRepository.fetchDaily()
        if (p != null) load(p) else loadPuzzleOfTheDay()
    }

    /** The offline puzzle of the day (the one the home-screen widget shows). */
    fun loadPuzzleOfTheDay() {
        exitRush(load = false)
        Daily.puzzleOfTheDay()?.let { load(it) } ?: next()
    }

    fun startRush() {
        job?.cancel(); rushJob?.cancel()
        rushSeen.clear()
        rush = Rush()
        rushNext()
        val end = System.currentTimeMillis() + RUSH_MS
        rushJob = viewModelScope.launch {
            while (rush?.over == false) {
                val left = end - System.currentTimeMillis()
                if (left <= 0) { endRush(); break }
                rush = rush?.copy(remainingMs = left)
                delay(250)
            }
        }
    }

    private fun rushNext() {
        val r = rush ?: return
        val p = PuzzleRepository.near(650 + r.score * 75, rushSeen) ?: run { endRush(); return }
        rushSeen += p.id
        load(p)
    }

    fun endRush() {
        val r = rush ?: return
        if (r.over) return
        job?.cancel(); rushJob?.cancel()
        val best = Daily.recordRush(r.score)
        if (r.score > 0) Daily.recordActivity()
        rush = r.copy(over = true, newBest = best, remainingMs = maxOf(0, r.remainingMs))
        state = PuzzleState.FAILED_SOLVED
        message = "Rush over — ${r.score} solved"
        SoundFx.play(if (best) Sfx.WIN else Sfx.DRAW)
        if (best) solvedKey++
    }

    fun exitRush(load: Boolean = true) {
        if (rush == null) return
        rushJob?.cancel(); job?.cancel()
        rush = null
        if (load) next()
    }

    fun loadOnline() = viewModelScope.launch {
        state = PuzzleState.LOADING; message = "Fetching a fresh puzzle…"
        val p = PuzzleRepository.fetchOnline()
        if (p != null) load(p) else { message = "Couldn't reach Lichess — here's a local puzzle."; next() }
    }

    fun import(uri: Uri, onDone: (Int) -> Unit) = viewModelScope.launch {
        val n = runCatching { PuzzleRepository.importFrom(getApplication(), uri) }.getOrDefault(0)
        onDone(n)
        if (n > 0) { theme = "all"; next() }
    }

    private fun load(p: Puzzle) {
        job?.cancel()
        puzzle = p; failed = false; ratingDelta = null; marks = emptyList(); selected = null; targets = emptyList()
        val moves = p.moveList
        val setup = moves.firstOrNull()?.takeIf { it != "--" }
        solution = moves.drop(1)
        model = ChessModel(p.fen)
        step = 0
        solverColor = if (setup != null) model.sideToMove.opposite() else model.sideToMove
        state = PuzzleState.LOADING
        bump()
        job = viewModelScope.launch {
            if (setup != null) {
                delay(if (rush != null) 420 else 700)
                model.play(setup)?.let { feedback(it.captured != null, it.isCheck) }
                bump()
            }
            state = PuzzleState.PLAYING
            message = "Find the best move for ${if (solverColor == PieceColor.WHITE) "White" else "Black"}"
        }
    }

    private fun bump() { version++ }

    fun tap(i: Int) {
        if (state != PuzzleState.PLAYING && state != PuzzleState.CORRECT_STEP) return
        if (model.sideToMove != solverColor) return
        val sel = selected
        if (sel != null && i in targets) { attempt(sel, i); return }
        val p = model.pieceAt(i)
        if (p != null && p.color == solverColor && sel != i) { selected = i; targets = model.legalTargets(i).map { sqIndex(it.to) }.distinct() }
        else { selected = null; targets = emptyList() }
    }

    fun dragStart(i: Int) { val p = model.pieceAt(i); if (p?.color == solverColor) { selected = i; targets = model.legalTargets(i).map { sqIndex(it.to) }.distinct() } }
    fun drop(from: Int, to: Int) { if (model.legalTargets(from).any { sqIndex(it.to) == to }) attempt(from, to) else selected = from }

    private fun attempt(from: Int, to: Int) {
        val moves = model.legalTargets(from).filter { sqIndex(it.to) == to }
        if (moves.isEmpty()) return
        if (moves.size > 1) {
            // Promotion: use the solution's piece if it matches this from/to, else ask.
            val expected = solution.getOrNull(step)
            val match = moves.firstOrNull { it.toUci() == expected }
            if (match != null) { check(match.toUci()); return }
            promotionPending = from to to; return
        }
        check(moves.first().toUci())
    }

    fun promote(type: PieceType?) {
        val (f, t) = promotionPending ?: return
        promotionPending = null
        if (type == null) return
        model.legalTargets(f).firstOrNull { sqIndex(it.to) == t && it.promotionPieceType == type }?.let { check(it.toUci()) }
    }

    private fun check(uci: String) {
        selected = null; targets = emptyList()
        val expected = solution.getOrNull(step) ?: return
        val ply = model.play(uci) ?: return
        val isMate = model.outcome()?.winner != null
        bump()
        if (uci == expected || isMate) {
            feedback(ply.captured != null, ply.isCheck)
            marks = listOf(SquareMark(sqIndex(ply.move.to), Color(0x667FD36E)))
            step++
            if (step >= solution.size || isMate) {
                if (rush != null) { rushSolved(); return }
                solved(); return
            }
            state = PuzzleState.CORRECT_STEP; message = "Correct! Keep going…"
            SoundFx.play(Sfx.CORRECT)
            job = viewModelScope.launch {
                delay(550)
                model.play(solution[step])?.let { feedback(it.captured != null, it.isCheck) }
                step++; bump()
                state = PuzzleState.PLAYING; message = "Your move"
            }
        } else if (rush != null) {
            rushMiss(ply.move.to.let { sqIndex(it) })
        } else {
            state = PuzzleState.WRONG; message = "Not quite — try again"
            marks = listOf(SquareMark(sqIndex(ply.move.to), Color(0x88FF4040)))
            shakeKey++
            SoundFx.play(Sfx.ILLEGAL); SoundFx.haptic(true)
            if (!failed) { failed = true; applyRating(false) }
            job = viewModelScope.launch {
                delay(650); model.undo(); marks = emptyList(); bump()
                state = PuzzleState.PLAYING; message = "Find the best move for ${if (solverColor == PieceColor.WHITE) "White" else "Black"}"
            }
        }
    }

    private fun rushSolved() {
        val r = rush ?: return
        rush = r.copy(score = r.score + 1)
        state = PuzzleState.SOLVED; message = "Solved! +1"
        SoundFx.play(Sfx.CORRECT)
        job = viewModelScope.launch { delay(380); rushNext() }
    }

    private fun rushMiss(to: Int) {
        val r = rush ?: return
        val strikes = r.strikes + 1
        rush = r.copy(strikes = strikes)
        state = PuzzleState.WRONG; message = "Miss! ${RUSH_STRIKES - strikes} lives left"
        marks = listOf(SquareMark(to, Color(0x88FF4040)))
        shakeKey++
        SoundFx.play(Sfx.ILLEGAL); SoundFx.haptic(true)
        job = viewModelScope.launch {
            delay(600)
            if (strikes >= RUSH_STRIKES) endRush() else rushNext()
        }
    }

    private fun feedback(capture: Boolean, check: Boolean) {
        SoundFx.play(when { check -> Sfx.CHECK; capture -> Sfx.CAPTURE; else -> Sfx.MOVE })
        if (capture) model.lastPly?.let {
            burst = BurstEvent(model.plies.size + (puzzle?.id?.hashCode() ?: 0), sqIndex(it.move.to), listOf(Color(0xFFE9B949), Color(0xFFFFF4D6), Color(0xFF8E5B2E)))
        }
    }

    private fun solved() {
        state = if (failed) PuzzleState.FAILED_SOLVED else PuzzleState.SOLVED
        message = if (failed) "Solved — but with a mistake" else "Puzzle solved! 🎉"
        SoundFx.play(Sfx.WIN)
        puzzle?.let { Prefs.markSolved(it.id) }
        if (!failed) { applyRating(true); solvedKey++ }
        Prefs.updateStats { it.copy(puzzlesSolved = it.puzzlesSolved + 1) }
        Daily.recordActivity()
    }

    private fun applyRating(win: Boolean) {
        val p = puzzle ?: return
        val r = Prefs.stats.value.puzzleRating
        val expected = 1.0 / (1 + 10.0.pow((p.rating - r) / 400.0))
        val delta = (32 * ((if (win) 1.0 else 0.0) - expected)).roundToInt()
        ratingDelta = delta
        Prefs.updateStats {
            val streak = if (win) it.puzzleStreak + 1 else 0
            it.copy(puzzleRating = (it.puzzleRating + delta).coerceIn(400, 3200), puzzleStreak = streak, bestStreak = maxOf(it.bestStreak, streak))
        }
    }

    fun hint() {
        if (rush != null) return
        if (state != PuzzleState.PLAYING) return
        val m = solution.getOrNull(step) ?: return
        marks = listOf(SquareMark(sqFromName(m.substring(0, 2)), Color(0x88E9B949)))
        if (!failed) { failed = true; applyRating(false) }
    }

    fun showSolution() {
        if (rush != null) return
        if (state == PuzzleState.SOLVED || state == PuzzleState.FAILED_SOLVED) return
        job?.cancel()
        if (!failed) { failed = true; applyRating(false) }
        job = viewModelScope.launch {
            state = PuzzleState.CORRECT_STEP; message = "Solution"
            while (step < solution.size) {
                model.play(solution[step])?.let { feedback(it.captured != null, it.isCheck) }
                step++; bump(); delay(800)
            }
            state = PuzzleState.FAILED_SOLVED; message = "That's the solution"
            puzzle?.let { Prefs.markSolved(it.id) }
        }
    }
}
