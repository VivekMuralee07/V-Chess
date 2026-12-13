package com.vchess.app.openings

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vchess.app.analysis.OpeningCoach
import com.vchess.app.analysis.OpeningFacts
import com.vchess.app.chess.ChessModel
import com.vchess.app.chess.OpeningBook
import com.vchess.app.chess.OpeningLibrary
import com.vchess.app.chess.StudyLine
import com.vchess.app.chess.sqIndex
import com.vchess.app.data.Prefs
import com.vchess.app.engine.ChessEngine
import com.vchess.app.engine.EngineLine
import com.vchess.app.engine.Engines
import com.vchess.app.engine.Eval
import com.vchess.app.audio.Sfx
import com.vchess.app.audio.SoundFx
import com.vchess.app.chess.Ply
import io.github.alluhemanth.chess.core.piece.PieceColor
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class StudyMode { STUDY, PRACTICE }

data class Feedback(val good: Boolean, val title: String, val text: String)

/**
 * Interactive opening trainer: step through a book line with notes, deviate freely with live
 * Stockfish analysis, or practise one side of the line with engine-checked feedback.
 */
class OpeningStudyViewModel(app: Application) : AndroidViewModel(app) {
    private val engine: ChessEngine by lazy { Engines.get(app) }

    var line by mutableStateOf<StudyLine?>(null); private set
    /** The guide's main line, kept while a trap line is loaded so the user can go back. */
    var mainKey by mutableStateOf<String?>(null); private set
    var model by mutableStateOf(ChessModel()); private set
    var version by mutableIntStateOf(0); private set
    var mode by mutableStateOf(StudyMode.STUDY); private set
    var flipped by mutableStateOf(false)
    var selected by mutableStateOf<Int?>(null); private set
    var targets by mutableStateOf<List<Int>>(emptyList()); private set
    var autoplay by mutableStateOf(false); private set

    /** Moves played on the board from the start (may leave the book line). */
    val played = mutableStateListOf<String>()
    /** Moves beyond [played] that "forward" can redo (book continuation or undone moves). */
    private val redo = mutableListOf<String>()

    // Engine
    val lineEvals = mutableStateListOf<Eval?>()
    var live by mutableStateOf<List<EngineLine>>(emptyList()); private set
    var liveFen by mutableStateOf(""); private set
    var liveDepth by mutableIntStateOf(0); private set
    private val evalCache = mutableStateMapOf<String, Eval>()
    private var liveJob: Job? = null
    private var lineJob: Job? = null

    // Practice
    var practiceSide by mutableStateOf(PieceColor.WHITE); private set
    var feedback by mutableStateOf<Feedback?>(null); private set
    var mistakes by mutableIntStateOf(0); private set
    var completed by mutableStateOf(false); private set
    var hintSquare by mutableStateOf<Int?>(null); private set
    private var busy = false

    // AI review
    var aiText by mutableStateOf<String?>(null); private set
    var aiLoading by mutableStateOf(false); private set
    private var aiFen: String? = null
    var aiForFen by mutableStateOf<String?>(null); private set

    val book: List<String> get() = line?.uci ?: emptyList()
    val startFen: String get() = line?.startFen ?: com.vchess.app.chess.START_FEN
    val isPosition: Boolean get() = line?.key?.startsWith("f:") == true
    /** Number of leading moves of [played] that follow the book. */
    val bookPly: Int get() { var i = 0; while (i < played.size && i < book.size && played[i] == book[i]) i++; return i }
    val onBook: Boolean get() = bookPly == played.size
    val atEnd: Boolean get() = redo.isEmpty()
    val nextBookMove: String? get() = if (onBook) book.getOrNull(played.size) else null
    val fen: String get() = model.fen

    fun load(key: String) {
        if (line?.key == key) return
        val l = OpeningLibrary.resolve(key) ?: return
        line = l
        if (key.startsWith("g:")) mainKey = key
        else if (mainKey == null && key.startsWith("t:")) mainKey = "g:" + key.split(':')[1]
        val repSide = com.vchess.app.data.Repertoire.get(key)?.side
        practiceSide = if ((repSide ?: l.guide?.side) == "Black") PieceColor.BLACK else PieceColor.WHITE
        flipped = if (key.startsWith("f:")) l.startFen.split(" ").getOrNull(1) == "b" else mode == StudyMode.PRACTICE && practiceSide == PieceColor.BLACK
        resetBoard()
        startLineEvals()
        refreshRepertoire()
    }

    /** Opens [key] straight into practice for the repertoire side (spaced-repetition review). */
    fun startReview(key: String) {
        load(key)
        if (mode != StudyMode.PRACTICE) { mode = StudyMode.PRACTICE; autoplay = false }
        startPractice(practiceSide)
    }

    // Repertoire
    var inRepertoire by mutableStateOf(false); private set
    fun refreshRepertoire() { inRepertoire = line?.key?.let { com.vchess.app.data.Repertoire.contains(it) } == true }
    fun toggleRepertoire() {
        val l = line ?: return
        if (com.vchess.app.data.Repertoire.contains(l.key)) com.vchess.app.data.Repertoire.remove(l.key)
        else com.vchess.app.data.Repertoire.add(l.key, l.title, if (practiceSide == PieceColor.BLACK) "Black" else "White")
        refreshRepertoire()
    }

    fun backToMain() { mainKey?.let { load(it) } }

    private fun resetBoard() {
        model = ChessModel(startFen); played.clear(); redo.clear(); redo.addAll(book)
        selected = null; targets = emptyList(); hintSquare = null
        feedback = null; completed = false; mistakes = 0
        changed()
    }

    private fun changed() {
        version++
        analyseLive()
    }

    // ---------- navigation ----------
    fun forward(): Boolean {
        val u = redo.firstOrNull() ?: return false
        val p = model.play(u) ?: return false
        redo.removeAt(0); played += u
        sound(p); clearSel(); changed(); return true
    }

    fun back(): Boolean {
        if (played.isEmpty()) return false
        model.undo(); redo.add(0, played.removeAt(played.lastIndex)); clearSel(); changed(); return true
    }

    fun toStart() { while (played.isNotEmpty()) { model.undo(); redo.add(0, played.removeAt(played.lastIndex)) }; clearSel(); changed() }
    fun toEnd() { var any = false; while (redo.isNotEmpty()) { val u = redo.first(); model.play(u) ?: break; redo.removeAt(0); played += u; any = true }; if (any) { clearSel(); changed() } }

    /** Jump to the position after [ply] moves of what is on the board or the redo list. */
    fun jump(ply: Int) {
        val all = played + redo
        if (ply !in 0..all.size) return
        toStart()
        repeat(ply) { val u = redo.first(); model.play(u); redo.removeAt(0); played += u }
        clearSel(); changed()
    }

    /** Return to the book line at the point where the moves left it. */
    fun backToBook() {
        val keep = bookPly
        while (played.size > keep) { model.undo(); played.removeAt(played.lastIndex) }
        redo.clear(); redo.addAll(book.drop(played.size)); clearSel(); feedback = null; changed()
    }

    fun toggleAutoplay() {
        autoplay = !autoplay
        if (autoplay) viewModelScope.launch {
            if (atEnd) toStart()
            while (autoplay && forward()) delay(1400)
            autoplay = false
        }
    }

    // ---------- modes ----------
    fun switchMode(m: StudyMode) {
        if (mode == m) return
        mode = m; autoplay = false
        if (m == StudyMode.PRACTICE) startPractice(practiceSide) else { feedback = null; hintSquare = null }
    }

    fun startPractice(side: PieceColor) {
        practiceSide = side; flipped = side == PieceColor.BLACK
        line?.key?.let { k -> if (com.vchess.app.data.Repertoire.contains(k)) com.vchess.app.data.Repertoire.setSide(k, if (side == PieceColor.BLACK) "Black" else "White") }
        resetBoard()
        opponentReply()
    }

    fun hint() {
        val u = nextBookMove ?: return
        hintSquare = com.vchess.app.chess.sqFromName(u.substring(0, 2))
        feedback = Feedback(true, "Hint", "Move the highlighted piece.")
    }

    fun showAnswer() {
        val u = nextBookMove ?: return
        feedback = Feedback(true, "Book move: ${model.sanOf(u)}", noteFor(played.size) ?: "")
        playUser(u, counted = false)
    }

    private fun opponentReply() {
        if (mode != StudyMode.PRACTICE || completed) return
        val u = nextBookMove
        if (u == null) { finishPractice(); return }
        if (model.sideToMove == practiceSide) return
        busy = true
        viewModelScope.launch {
            delay(550)
            model.play(u)?.let { p -> played += u; redo.clear(); redo.addAll(book.drop(played.size)); sound(p) }
            busy = false; changed()
            if (nextBookMove == null) finishPractice()
        }
    }

    private fun finishPractice() {
        if (completed) return
        completed = true
        val id = line?.guide?.id
        if (mistakes == 0 && id != null && line?.key?.startsWith("g:") == true) OpeningLibrary.markMastered(id)
        line?.key?.let { k -> if (com.vchess.app.data.Repertoire.contains(k)) com.vchess.app.data.Repertoire.record(k, mistakes) }
        com.vchess.app.data.Daily.recordActivity()
        feedback = Feedback(true, if (mistakes == 0) "Line mastered!" else "Line complete",
            if (mistakes == 0) "You played every book move without a mistake." else "Finished with $mistakes mistake(s). Try again for a clean run.")
        SoundFx.play(Sfx.WIN)
    }

    // ---------- board input ----------
    val canMove: Boolean get() = !busy && !autoplay && !(mode == StudyMode.PRACTICE && (completed || model.sideToMove != practiceSide))

    fun onSquareTap(sq: Int) {
        if (!canMove) return
        val sel = selected
        if (sel != null && sq in targets) { tryMove(sel, sq); return }
        val p = model.pieceAt(sq)
        if (p != null && p.color == model.sideToMove && sq != sel) {
            selected = sq; targets = model.legalTargets(sq).map { sqIndex(it.to) }
        } else clearSel()
    }

    fun onDragStart(sq: Int) {
        if (!canMove) return
        val p = model.pieceAt(sq) ?: return
        if (p.color != model.sideToMove) return
        selected = sq; targets = model.legalTargets(sq).map { sqIndex(it.to) }
    }

    fun onDrop(from: Int, to: Int) { if (to in targets) tryMove(from, to) else clearSel() }

    private fun clearSel() { selected = null; targets = emptyList() }

    private fun tryMove(from: Int, to: Int) {
        val cands = model.legalTargets(from).filter { sqIndex(it.to) == to }
        val mv = cands.firstOrNull { it.promotionPieceType == null || it.promotionPieceType?.name == "QUEEN" } ?: cands.firstOrNull() ?: return
        val uci = mv.toUci()
        if (mode == StudyMode.PRACTICE) practiceMove(uci) else studyMove(uci)
    }

    private fun studyMove(uci: String) {
        val p = model.play(uci) ?: return
        played += uci
        if (redo.firstOrNull() == uci) redo.removeAt(0) else { redo.clear(); if (onBook) redo.addAll(book.drop(played.size)) }
        sound(p); clearSel(); changed()
    }

    private fun playUser(uci: String, counted: Boolean) {
        val p = model.play(uci) ?: return
        played += uci; redo.clear(); redo.addAll(book.drop(played.size))
        sound(p); clearSel(); hintSquare = null; changed()
        if (counted) feedback = Feedback(true, "Correct: ${p.san}", noteFor(played.size - 1) ?: "That's the book move.")
        if (nextBookMove == null) finishPractice() else opponentReply()
    }

    private fun practiceMove(uci: String) {
        val expected = nextBookMove ?: return
        if (uci == expected) { playUser(uci, counted = true); return }
        // Wrong move: show it briefly, compare with the book move using Stockfish, then take it back.
        mistakes++
        val before = model.fen
        val bookSan = model.sanOf(expected) ?: expected
        val p = model.play(uci) ?: return
        played += uci; clearSel(); SoundFx.play(Sfx.ILLEGAL); changed()
        busy = true
        feedback = Feedback(false, "Not the book move", "${p.san} is not part of this line. Checking it with Stockfish…")
        viewModelScope.launch {
            val mine = evalAfter(before, uci)
            val bookEval = evalAfter(before, expected)
            val white = practiceSide == PieceColor.WHITE
            val loss = if (mine != null && bookEval != null) (if (white) bookEval.score - mine.score else mine.score - bookEval.score) else null
            val verdict = when {
                loss == null -> ""
                loss <= 20 -> "Stockfish thinks it is about as good (${mine!!.display} vs ${bookEval!!.display}), but it leads to different positions than this opening."
                loss <= 80 -> "Stockfish rates it a bit worse: ${mine!!.display} instead of ${bookEval!!.display}."
                else -> "Stockfish says it is clearly worse: ${mine!!.display} instead of ${bookEval!!.display}."
            }
            delay(900)
            model.undo(); played.removeAt(played.lastIndex); busy = false; changed()
            feedback = Feedback(false, "Try again: ${p.san} isn't the book move", "$verdict Hint: the book move starts with the piece on ${expected.substring(0, 2)}. (Book: tap \"Show move\" to see $bookSan.)")
        }
    }

    private suspend fun evalAfter(fen: String, uci: String): Eval? {
        val m = runCatching { ChessModel(fen) }.getOrNull() ?: return null
        m.play(uci) ?: return null
        val f = m.fen
        evalCache[f]?.let { return it }
        val r = runCatching { engine.analyse(f, 12, 1, 600) }.getOrNull() ?: return null
        return r.lines.firstOrNull()?.eval?.also { evalCache[f] = it }
    }

    fun noteFor(ply: Int): String? = line?.notes?.getOrNull(ply)?.takeIf { ply < bookPly || (ply == played.size && onBook) }

    // ---------- engine ----------
    private fun startLineEvals() {
        lineJob?.cancel()
        lineEvals.clear(); repeat(book.size + 1) { lineEvals += null }
        val b = book
        lineJob = viewModelScope.launch {
            val m = ChessModel(startFen)
            for (i in 0..b.size) {
                if (i > 0) m.play(b[i - 1]) ?: break
                val f = m.fen
                val e = evalCache[f] ?: runCatching { engine.analyse(f, 14, 1, 900) }.getOrNull()?.lines?.firstOrNull()?.eval
                if (e != null) { evalCache[f] = e; if (i < lineEvals.size) lineEvals[i] = e }
            }
        }
    }

    private fun analyseLive() {
        val f = model.fen
        if (f == liveFen && live.isNotEmpty()) return
        liveJob?.cancel()
        live = emptyList(); liveFen = f; liveDepth = 0
        if (model.outcome() != null) return
        liveJob = viewModelScope.launch {
            delay(150)
            for (d in listOf(10, 16)) {
                val r = runCatching { engine.analyse(f, d, 3, if (d < 12) 400 else 2500) }.getOrNull() ?: break
                if (model.fen != f) break
                if (r.lines.isNotEmpty()) { live = r.lines.take(3); liveDepth = r.lines.first().depth.coerceAtLeast(d); evalCache[f] = r.lines.first().eval }
            }
        }
    }

    val currentEval: Eval? get() = live.firstOrNull()?.eval ?: evalCache[model.fen]

    fun pvToSan(fen: String, pv: List<String>, max: Int = 8): String {
        val m = runCatching { ChessModel(fen) }.getOrNull() ?: return ""
        val start = m.sideToMove == PieceColor.WHITE
        val parts = mutableListOf<String>()
        for (u in pv.take(max)) { val p = m.play(u) ?: break; parts += p.san }
        return OpeningCoach.numbered(parts, start).let { if (!start) it.replaceFirst("1...", "…") else it.replaceFirst(Regex("^1\\. "), "") }
    }

    fun sanList(): List<String> {
        val m = ChessModel(startFen); return played.mapNotNull { m.play(it)?.san }
    }

    private fun sound(p: Ply) = SoundFx.play(when {
        p.isCheck -> Sfx.CHECK; p.isCastle -> Sfx.CASTLE; p.captured != null -> Sfx.CAPTURE; else -> Sfx.MOVE })

    fun bookSans(): List<String> { val m = ChessModel(startFen); return book.mapNotNull { m.play(it)?.san } }

    val positionName: String? get() = OpeningBook.lookup(model.fen)?.display
        ?: model.plies.reversed().firstNotNullOfOrNull { OpeningBook.lookup(it.fenAfter) }?.display

    // ---------- AI ----------
    fun requestAiReview() {
        val l = line ?: return
        val f = model.fen
        if (aiLoading || (aiForFen == f && aiText != null)) return
        aiLoading = true; aiFen = f
        val facts = OpeningFacts(l, sanList(), bookPly, positionName, f, currentEval, liveDepth,
            live.map { pvToSan(f, it.pv, 8) to it.eval }, lineEvals.toList())
        viewModelScope.launch {
            val text = OpeningCoach.review(Prefs.settings.value.claudeApiKey, facts)
            if (aiFen == f) { aiText = text; aiForFen = f }
            aiLoading = false
        }
    }
}
