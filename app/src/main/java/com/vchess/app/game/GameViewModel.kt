package com.vchess.app.game

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vchess.app.audio.Sfx
import com.vchess.app.audio.SoundFx
import com.vchess.app.chess.ChessModel
import com.vchess.app.chess.EndReason
import com.vchess.app.chess.Outcome
import com.vchess.app.chess.Ply
import com.vchess.app.chess.START_FEN
import com.vchess.app.chess.TimeControl
import com.vchess.app.chess.label
import com.vchess.app.chess.sqFromName
import com.vchess.app.chess.sqIndex
import com.vchess.app.data.Prefs
import com.vchess.app.data.SavedGame
import com.vchess.app.data.SavedGames
import com.vchess.app.engine.ChessEngine
import com.vchess.app.engine.Difficulty
import com.vchess.app.engine.EngineClock
import com.vchess.app.engine.Engines
import com.vchess.app.engine.FallbackEngine
import com.vchess.app.online.OnlineEvent
import com.vchess.app.online.OnlineSession
import com.vchess.app.ui.board.BoardArrow
import com.vchess.app.ui.board.BurstEvent
import io.github.alluhemanth.chess.core.piece.Piece
import io.github.alluhemanth.chess.core.piece.PieceColor
import io.github.alluhemanth.chess.core.piece.PieceType
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import com.vchess.app.data.ActiveGame
import com.vchess.app.data.ActiveGameStore
import com.vchess.app.online.SyncState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.mutableStateMapOf
import com.vchess.app.analysis.MoveClass
import com.vchess.app.analysis.classifyMove
import com.vchess.app.engine.Eval

enum class GameMode { ENGINE, LOCAL, ONLINE }

data class ChatLine(val fromMe: Boolean, val name: String, val text: String)

class GameViewModel(app: Application) : AndroidViewModel(app) {
    private val engine: ChessEngine by lazy { Engines.get(app) }
    private val fallback by lazy { FallbackEngine() }

    var model by mutableStateOf(ChessModel()); private set
    var version by mutableStateOf(0); private set
    var mode by mutableStateOf(GameMode.LOCAL); private set
    var playerColor by mutableStateOf<PieceColor?>(null); private set   // null = both (local)
    var difficulty by mutableStateOf(Difficulty.INTERMEDIATE); private set
    var timeControl by mutableStateOf(TimeControl(300, 3)); private set
    var whiteName by mutableStateOf("White"); private set
    var blackName by mutableStateOf("Black"); private set

    var selected by mutableStateOf<Int?>(null); private set
    var legalTargets by mutableStateOf<List<Int>>(emptyList()); private set
    var promotionPending by mutableStateOf<Pair<Int, Int>?>(null); private set
    var flipped by mutableStateOf(false)
    var viewPly by mutableStateOf<Int?>(null); private set   // null = live position
    var outcome by mutableStateOf<Outcome?>(null); private set
    var savedGameId by mutableStateOf<Long?>(null); private set
    var engineThinking by mutableStateOf(false); private set
    var hintArrow by mutableStateOf<BoardArrow?>(null); private set
    var burst by mutableStateOf<BurstEvent?>(null); private set
    var shakeKey by mutableStateOf(0); private set
    var toast by mutableStateOf<Pair<Int, String>?>(null); private set
    var whiteMs by mutableStateOf(0L); private set
    var blackMs by mutableStateOf(0L); private set
    var clockRunning by mutableStateOf(false); private set
    var drawOffered by mutableStateOf(false); private set
    var rematchOffered by mutableStateOf(false); private set
    var chat by mutableStateOf<List<ChatLine>>(emptyList()); private set
    var hintsUsed by mutableStateOf(0); private set
    /** Rating change from the game just finished (vs the computer only). */
    var ratedResult by mutableStateOf<com.vchess.app.data.RatedGame?>(null); private set

    // ---- live evaluation bar (engine & local games only: never in online play) ----
    /** Stockfish evaluation per position (keyed by FEN without move counters), White's view. */
    private val evals = mutableStateMapOf<String, Eval>()
    private val bestMoves = HashMap<String, String?>()
    private var evalJob: Job? = null
    var showEval by mutableStateOf(Prefs.settings.value.showEvalBar); private set

    /** Games vs the computer are rated until a hint or takeback is used. */
    var rated by mutableStateOf(true); private set
    /** Online: the opponent has gone quiet (reconnecting); cleared when they are heard again. */
    var opponentDisconnected by mutableStateOf(false); private set

    // ---- pre-moves, move confirmation, analysis panel data ----
    /** Queued move (from, to) made during the opponent's turn; played as soon as it is legal. */
    var premove by mutableStateOf<Pair<Int, Int>?>(null); private set
    var premoveSelected by mutableStateOf<Int?>(null); private set
    var premoveTargets by mutableStateOf<List<Int>>(emptyList()); private set
    /** Move waiting for the player's confirmation (when "Confirm moves" is on). */
    var pendingConfirm by mutableStateOf<String?>(null); private set
    /** Stockfish's top lines for the live position (Analysis tab). */
    var topLines by mutableStateOf<List<com.vchess.app.engine.EngineLine>>(emptyList()); private set
    var topLinesFen by mutableStateOf(""); private set
    /** Milliseconds spent on each move (index = ply). */
    val moveTimes = androidx.compose.runtime.mutableStateListOf<Long>()
    private var turnStartedAt = 0L

    private var engineJob: Job? = null
    private var clockJob: Job? = null
    private var onlineJob: Job? = null
    private var lowTimeWarned = mutableSetOf<PieceColor>()
    private var toastCounter = 0

    init {
        onlineJob = viewModelScope.launch { OnlineSession.events.collect { onOnline(it) } }
        // Lets the online session answer a reconnecting opponent's sync request with our move list.
        OnlineSession.stateProvider = {
            if (mode == GameMode.ONLINE && outcome == null) com.vchess.app.online.SyncState(model.plies.map { it.uci }, whiteMs, blackMs) else null
        }
    }

    // ---------------- setup ----------------

    /** The endgame drill being played, if any (unrated; success is recorded when the goal is reached). */
    var drill by mutableStateOf<com.vchess.app.data.EndgameDrill?>(null); private set
    var drillPassed by mutableStateOf<Boolean?>(null); private set

    fun startEndgameDrill(d: com.vchess.app.data.EndgameDrill) {
        startEngineGame(Difficulty.of(10), if (d.playerWhite) PieceColor.WHITE else PieceColor.BLACK, TimeControl.UNLIMITED, d.fen, d)
    }

    fun startEngineGame(level: Difficulty, color: PieceColor?, tc: TimeControl, startFen: String = START_FEN,
                        drill: com.vchess.app.data.EndgameDrill? = null) {
        this.drill = drill; drillPassed = null
        val me = color ?: if (Math.random() < 0.5) PieceColor.WHITE else PieceColor.BLACK
        mode = GameMode.ENGINE; difficulty = level; playerColor = me
        val name = Prefs.settings.value.playerName
        val persona = com.vchess.app.ui.components.BotPersonas.of(level.level)
        val bot = if (level.level == 10) "${level.title} (${level.elo})" else "${persona.name} · ${level.title} (${level.elo})"
        whiteName = if (me == PieceColor.WHITE) name else bot
        blackName = if (me == PieceColor.WHITE) bot else name
        reset(tc, startFen)
        // Only games from the normal starting position count for the rating.
        if (startFen.substringBefore(' ') != START_FEN.substringBefore(' ') || drill != null) rated = false
        flipped = me == PieceColor.BLACK
        viewModelScope.launch { runCatching { engine.newGame() } }
        maybeEngineMove()
    }

    fun startLocalGame(tc: TimeControl, startFen: String = START_FEN) {
        drill = null; drillPassed = null
        mode = GameMode.LOCAL; playerColor = null
        whiteName = "White"; blackName = "Black"
        reset(tc, startFen); flipped = false
    }

    fun startOnlineGame(iAmWhite: Boolean, opponent: String, tc: TimeControl) {
        drill = null; drillPassed = null
        mode = GameMode.ONLINE
        playerColor = if (iAmWhite) PieceColor.WHITE else PieceColor.BLACK
        val me = Prefs.settings.value.playerName
        whiteName = if (iAmWhite) me else opponent
        blackName = if (iAmWhite) opponent else me
        reset(tc, START_FEN)
        flipped = !iAmWhite
        chat = emptyList()
    }

    private fun reset(tc: TimeControl, fen: String) {
        engineJob?.cancel(); clockJob?.cancel()
        timeControl = tc
        model = ChessModel(fen)
        whiteMs = tc.baseSeconds * 1000L; blackMs = tc.baseSeconds * 1000L
        outcome = null; savedGameId = null; selected = null; legalTargets = emptyList(); promotionPending = null
        viewPly = null; hintArrow = null; drawOffered = false; rematchOffered = false; engineThinking = false
        hintsUsed = 0; lowTimeWarned.clear(); clockRunning = false; ratedResult = null
        rated = true; opponentDisconnected = false
        premove = null; premoveSelected = null; premoveTargets = emptyList(); pendingConfirm = null
        topLines = emptyList(); topLinesFen = ""; moveTimes.clear(); turnStartedAt = System.currentTimeMillis()
        evalJob?.cancel(); evals.clear(); bestMoves.clear()
        bump(); SoundFx.play(Sfx.START)
        requestEval()
    }

    private fun bump() { version++ }

    fun showToast(msg: String) { toast = (++toastCounter) to msg }

    // ---------------- derived view data ----------------

    val displayPieces: Array<Piece?> get() {
        version
        val vp = viewPly ?: return model.pieces()
        return if (vp < 0) ChessModel(model.startFen).pieces() else ChessModel(model.plies[vp].fenAfter).pieces()
    }

    val displayLastMove: Pair<Int, Int>? get() {
        version
        val idx = viewPly ?: (model.plies.size - 1)
        val p = model.plies.getOrNull(idx) ?: return null
        return sqIndex(p.move.from) to sqIndex(p.move.to)
    }

    val checkSquare: Int? get() {
        version
        val idx = viewPly ?: (model.plies.size - 1)
        val p = model.plies.getOrNull(idx) ?: return null
        if (!p.isCheck) return null
        val m = if (viewPly == null) model else ChessModel(p.fenAfter)
        return m.kingIndex(m.sideToMove)
    }

    val isMyTurn: Boolean get() {
        version
        if (outcome != null || viewPly != null) return false
        val pc = playerColor ?: return true
        return model.sideToMove == pc
    }

    val activeColor: PieceColor get() { version; return model.sideToMove }

    /** Named opening reached so far (Lichess opening database). */
    val opening: com.vchess.app.chess.Opening? get() {
        version
        val n = viewPly?.plus(1) ?: model.plies.size
        return com.vchess.app.chess.OpeningBook.forGame(model.startFen, model.plies.take(minOf(n, 40)).map { it.fenAfter })
    }

    // ---------------- interaction ----------------

    /** Pre-moves: on the opponent's turn the player may queue their next move (engine and online games). */
    val canPremove: Boolean get() {
        version
        val pc = playerColor ?: return false
        return Prefs.settings.value.premoves && outcome == null && viewPly == null && promotionPending == null &&
            (mode == GameMode.ENGINE || mode == GameMode.ONLINE) && model.sideToMove != pc
    }

    /** Colour the player may currently pick up on the board (own pieces on their turn, or for a pre-move). */
    val draggableColor: PieceColor? get() = when {
        isMyTurn -> activeColor
        canPremove -> playerColor
        else -> null
    }

    private fun premoveTargetsFor(from: Int): List<Int> {
        val pc = playerColor ?: return emptyList()
        // Approximation: our legal moves as if it were our turn now (validated again when it really is).
        val f = model.fen.split(" ").toMutableList()
        if (f.size < 4) return emptyList()
        f[1] = if (pc == PieceColor.WHITE) "w" else "b"; f[3] = "-"
        return runCatching { ChessModel(f.joinToString(" ")).legalTargets(from).map { sqIndex(it.to) }.distinct() }.getOrDefault(emptyList())
    }

    private fun premoveTap(index: Int) {
        val sel = premoveSelected
        val piece = model.pieceAt(index)
        when {
            sel != null && index in premoveTargets -> { premove = sel to index; premoveSelected = null; premoveTargets = emptyList(); SoundFx.haptic() }
            piece != null && piece.color == playerColor && sel != index -> { premoveSelected = index; premoveTargets = premoveTargetsFor(index); premove = null }
            else -> clearPremove()
        }
    }

    fun clearPremove() { premove = null; premoveSelected = null; premoveTargets = emptyList() }

    private fun tryPremove() {
        val (from, to) = premove ?: return
        premove = null
        if (!isMyTurn) return
        val moves = model.legalTargets(from).filter { sqIndex(it.to) == to }
        val m = moves.firstOrNull { it.promotionPieceType == null || it.promotionPieceType == PieceType.QUEEN } ?: return
        commitMove(m.toUci())
    }

    fun confirmPending() { val u = pendingConfirm ?: return; pendingConfirm = null; commitMove(u) }
    fun cancelPending() { pendingConfirm = null; selected = null; legalTargets = emptyList() }

    /** Plays a move, or holds it for confirmation when "Confirm moves" is on. */
    private fun submit(uci: String) {
        if (Prefs.settings.value.confirmMoves && mode != GameMode.LOCAL) {
            pendingConfirm = uci; selected = null; legalTargets = emptyList(); return
        }
        commitMove(uci)
    }

    fun onSquareTap(index: Int) {
        if (viewPly != null) { viewPly = null; return }
        if (pendingConfirm != null) { cancelPending(); return }
        if (canPremove) { premoveTap(index); return }
        if (!isMyTurn || promotionPending != null) return
        val piece = model.pieceAt(index)
        val sel = selected
        if (sel != null && index in legalTargets) { tryMove(sel, index); return }
        if (piece != null && piece.color == model.sideToMove && sel != index) select(index)
        else { selected = null; legalTargets = emptyList() }
    }

    fun onDragStart(index: Int) {
        if (viewPly != null) viewPly = null
        if (canPremove) { val p = model.pieceAt(index); if (p?.color == playerColor) { premoveSelected = index; premoveTargets = premoveTargetsFor(index) }; return }
        if (!isMyTurn) return
        val piece = model.pieceAt(index) ?: return
        if (piece.color == model.sideToMove) select(index)
    }

    fun onDrop(from: Int, to: Int) {
        if (canPremove) { if (to in premoveTargetsFor(from)) { premove = from to to; premoveSelected = null; premoveTargets = emptyList() }; return }
        if (!isMyTurn) return
        if (model.legalTargets(from).any { sqIndex(it.to) == to }) tryMove(from, to)
        else { if (model.pieceAt(to)?.color != model.sideToMove) { shakeKey++; SoundFx.play(Sfx.ILLEGAL) }; selected = from }
    }

    private fun select(index: Int) {
        selected = index
        legalTargets = model.legalTargets(index).map { sqIndex(it.to) }.distinct()
        SoundFx.haptic()
    }

    private fun tryMove(from: Int, to: Int) {
        val moves = model.legalTargets(from).filter { sqIndex(it.to) == to }
        if (moves.isEmpty()) return
        if (moves.size > 1 && moves.any { it.promotionPieceType != null }) {
            if (Prefs.settings.value.autoQueen) submit(moves.first { it.promotionPieceType == PieceType.QUEEN }.toUci())
            else promotionPending = from to to
            return
        }
        submit(moves.first().toUci())
    }

    fun choosePromotion(type: PieceType?) {
        val (from, to) = promotionPending ?: return
        promotionPending = null
        if (type == null) { selected = null; legalTargets = emptyList(); return }
        val m = model.legalTargets(from).firstOrNull { sqIndex(it.to) == to && it.promotionPieceType == type } ?: return
        submit(m.toUci())
    }

    private fun commitMove(uci: String) {
        applyMove(uci) ?: return
        if (mode == GameMode.ONLINE) OnlineSession.sendMove(uci, model.plies.size - 1, whiteMs, blackMs)
        if (outcome == null) maybeEngineMove()
    }

    private fun applyMove(uci: String): Ply? {
        val mover = model.sideToMove
        val ply = model.play(uci) ?: return null
        val now = System.currentTimeMillis()
        while (moveTimes.size < model.plies.size - 1) moveTimes.add(0L)
        moveTimes.add(if (turnStartedAt > 0) now - turnStartedAt else 0L)
        turnStartedAt = now
        selected = null; legalTargets = emptyList(); hintArrow = null; drawOffered = false
        if (!timeControl.isUnlimited && model.plies.size > 1) {
            if (mover == PieceColor.WHITE) whiteMs += timeControl.incrementSeconds * 1000L
            else blackMs += timeControl.incrementSeconds * 1000L
        }
        feedback(ply)
        bump()
        requestEval()
        model.outcome()?.let { finish(it); return ply }
        if (!timeControl.isUnlimited && !clockRunning && model.plies.isNotEmpty()) startClock()
        persist()
        // The opponent just moved: play a queued pre-move (after a short beat so the reply animates).
        if (premove != null && playerColor != null && mover != playerColor) viewModelScope.launch { delay(120); tryPremove() }
        return ply
    }

    private fun feedback(ply: Ply) {
        when {
            ply.isCheck -> SoundFx.play(Sfx.CHECK)
            ply.isPromotion -> SoundFx.play(Sfx.PROMOTE)
            ply.isCastle -> SoundFx.play(Sfx.CASTLE)
            ply.captured != null -> SoundFx.play(Sfx.CAPTURE)
            else -> SoundFx.play(Sfx.MOVE)
        }
        if (ply.captured != null) {
            val colors = if (ply.captured.color == PieceColor.WHITE)
                listOf(Color(0xFFFFF4D6), Color(0xFFE9B949), Color(0xFFD9C7A5)) else listOf(Color(0xFF3B2A1A), Color(0xFF8E5B2E), Color(0xFFE9B949))
            burst = BurstEvent(model.plies.size, sqIndex(ply.move.to), colors)
        }
        SoundFx.haptic(ply.captured != null || ply.isCheck)
    }

    // ---------------- engine ----------------

    private fun maybeEngineMove() {
        if (mode != GameMode.ENGINE || outcome != null) return
        val pc = playerColor ?: return
        if (model.sideToMove == pc) return
        evalJob?.cancel()   // the engine's move has priority over the live evaluation (and its clock is running)
        engineJob?.cancel()
        engineJob = viewModelScope.launch {
            engineThinking = true
            val fen = model.fen
            val started = System.currentTimeMillis()
            val clock = if (timeControl.isUnlimited) null else EngineClock(whiteMs, blackMs, timeControl.incrementSeconds * 1000L)
            var res = runCatching { engine.bestMove(fen, difficulty, clock) }.getOrNull()
            val best = res?.bestMove
            if (best == null || model.findMove(best) == null) res = fallback.bestMove(fen, difficulty, clock)
            val minThink = if (difficulty.level <= 3) 600L else 350L
            val elapsed = System.currentTimeMillis() - started
            if (elapsed < minThink) delay(minThink - elapsed)
            engineThinking = false
            if (isActive && model.fen == fen && outcome == null) res.bestMove?.let { applyMove(it) }
        }
    }

    /** True when using a hint or takeback now would make a rated game unrated. */
    val assistanceCostsRating: Boolean get() = mode == GameMode.ENGINE && rated && outcome == null

    private fun markUnrated() {
        if (mode == GameMode.ENGINE && rated) { rated = false; showToast("Hint/takeback used: this game is now unrated") }
    }

    fun requestHint() {
        if (!isMyTurn || mode == GameMode.ONLINE) return
        markUnrated()
        persist()
        viewModelScope.launch {
            engineThinking = true
            val r = runCatching { engine.analyse(model.fen, 14, 1, 1200) }.getOrNull()?.takeIf { it.bestMove != null }
                ?: fallback.analyse(model.fen, 2)
            engineThinking = false
            r.bestMove?.let {
                hintArrow = BoardArrow(sqFromName(it.substring(0, 2)), sqFromName(it.substring(2, 4)), Color(0xCCE9B949))
                hintsUsed++
            }
        }
    }

    fun takeBack() {
        if (outcome != null || mode == GameMode.ONLINE) return
        engineJob?.cancel(); engineThinking = false
        if (model.plies.isEmpty()) return
        markUnrated()
        clearPremove(); pendingConfirm = null
        model.undo()
        if (mode == GameMode.ENGINE && playerColor != null && model.sideToMove != playerColor && model.plies.isNotEmpty()) model.undo()
        if (mode == GameMode.ENGINE && model.sideToMove != playerColor) { bump(); persist(); maybeEngineMove(); return }
        selected = null; legalTargets = emptyList(); hintArrow = null; viewPly = null
        while (moveTimes.size > model.plies.size) moveTimes.removeAt(moveTimes.lastIndex)
        turnStartedAt = System.currentTimeMillis()
        bump(); SoundFx.play(Sfx.MOVE)
        persist()
        requestEval()
    }

    // ---------------- live evaluation ----------------

    val evalAvailable: Boolean get() = mode != GameMode.ONLINE

    fun toggleEval() {
        showEval = !showEval
        Prefs.update { it.copy(showEvalBar = showEval) }
        requestEval()
    }

    private fun key(fen: String) = ChessModel.positionKey(fen)

    /**
     * Evaluates, in the background, the current position and the two before it (needed to rate the
     * last two moves), skipping cached ones. Against the computer this only runs on the player's turn:
     * it never competes with the engine's search or eats into the engine's clock, and it is cancelled
     * as soon as the engine has to move.
     */
    private fun requestEval() {
        if (!showEval || !evalAvailable) return
        if (mode == GameMode.ENGINE && outcome == null && playerColor != null && model.sideToMove != playerColor) return
        val n = model.plies.size
        val fens = listOf(n, n - 1, n - 2).filter { it >= 0 }.map { fenAt(it) }.distinct().filter { !evals.containsKey(key(it)) }
        if (fens.isEmpty()) return
        evalJob?.cancel()
        evalJob = viewModelScope.launch {
            for (fen in fens) {
                val k = key(fen)
                if (evals.containsKey(k)) continue
                val terminal = withContext(Dispatchers.Default) { ChessModel(fen).outcome() }
                if (terminal != null) {
                    evals[k] = when (terminal.winner) { PieceColor.WHITE -> Eval(mate = 1); PieceColor.BLACK -> Eval(mate = -1); null -> Eval(0) }
                    bestMoves[k] = null
                    continue
                }
                val isCurrent = fen == fens.first()
                val r = attempt { engine.analyse(fen, 12, if (isCurrent) 3 else 1, if (isCurrent) 450 else 350) }?.takeIf { it.lines.isNotEmpty() }
                    ?: attempt { fallback.analyse(fen, 2) } ?: continue
                ensureActive()
                evals[k] = r.eval
                bestMoves[k] = r.bestMove
                if (isCurrent) { topLines = r.lines.take(3); topLinesFen = fen }
            }
        }
    }

    /** Like runCatching, but lets coroutine cancellation propagate. */
    private suspend fun <T> attempt(block: suspend () -> T): T? = try { block() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }

    /** Live rating of ply [i] (null until both surrounding positions are evaluated). */
    fun ratingAt(i: Int): MoveClass? {
        version
        val ply = model.plies.getOrNull(i) ?: return null
        val before = evals[key(fenAt(i))] ?: return null
        val after = evals[key(fenAt(i + 1))] ?: return null
        return classifyMove(ply.moved.color == PieceColor.WHITE, before, after, bestMoves[key(fenAt(i))] == ply.uci, i)
    }

    /** Evaluation history for the Analysis tab: one value per position so far (gaps filled forward). */
    val evalHistory: List<Eval> get() {
        version
        val out = mutableListOf<Eval>()
        for (i in 0..model.plies.size) {
            val e = evals[key(fenAt(i))] ?: out.lastOrNull() ?: continue
            out += e
        }
        return out
    }

    /** A principal variation as SAN (first [max] moves). */
    fun pvToSan(fen: String, pv: List<String>, max: Int = 6): String {
        val m = runCatching { ChessModel(fen) }.getOrNull() ?: return ""
        val parts = mutableListOf<String>()
        for (u in pv.take(max)) { val p = m.play(u) ?: break; parts += p.san }
        return parts.joinToString(" ")
    }

    /** Index of the position on screen: number of plies played up to it. */
    private val shownIndex: Int get() = viewPly?.plus(1) ?: model.plies.size

    private fun fenAt(index: Int): String = if (index <= 0) model.startFen else model.plies[index - 1].fenAfter

    /** Evaluation of the position on screen, or the latest earlier one while the engine is still working. */
    val displayEval: Eval? get() {
        version
        var i = shownIndex
        while (i >= 0) { evals[key(fenAt(i))]?.let { return it }; i-- }
        return null
    }

    /** Rating of the move that led to the position on screen (null until both evaluations are in). */
    val shownMoveRating: Pair<MoveClass, Ply>? get() {
        version
        val n = shownIndex
        if (n <= 0) return null
        val ply = model.plies.getOrNull(n - 1) ?: return null
        val before = evals[key(fenAt(n - 1))] ?: return null
        val after = evals[key(fenAt(n))] ?: return null
        val best = bestMoves[key(fenAt(n - 1))]
        return classifyMove(ply.moved.color == PieceColor.WHITE, before, after, best == ply.uci, n - 1) to ply
    }

    // ---------------- clocks ----------------

    private fun startClock() {
        clockJob?.cancel()
        clockRunning = true
        clockJob = viewModelScope.launch {
            var last = System.nanoTime()
            while (isActive && outcome == null) {
                delay(100)
                val now = System.nanoTime(); val dt = (now - last) / 1_000_000; last = now
                if (model.sideToMove == PieceColor.WHITE) whiteMs = (whiteMs - dt).coerceAtLeast(0) else blackMs = (blackMs - dt).coerceAtLeast(0)
                val side = model.sideToMove
                val left = if (side == PieceColor.WHITE) whiteMs else blackMs
                if (left in 1..10_000 && side !in lowTimeWarned && (playerColor == null || playerColor == side)) {
                    lowTimeWarned += side; SoundFx.play(Sfx.LOW_TIME)
                }
                if (left <= 0) { flag(side); break }
            }
        }
    }

    private fun flag(side: PieceColor) {
        if (mode == GameMode.ONLINE && side != playerColor) OnlineSession.claimFlag()
        val winner = side.opposite()
        finish(if (model.hasMatingMaterial(winner)) Outcome(winner, EndReason.TIMEOUT) else Outcome(null, EndReason.TIMEOUT_VS_INSUFFICIENT))
    }

    // ---------------- resign / draw ----------------

    fun resign() {
        if (outcome != null) return
        val loser = playerColor ?: model.sideToMove
        if (mode == GameMode.ONLINE) OnlineSession.resign()
        finish(Outcome(loser.opposite(), EndReason.RESIGNATION))
    }

    fun offerDraw() {
        if (outcome != null) return
        when (mode) {
            GameMode.LOCAL -> finish(Outcome(null, EndReason.AGREEMENT))
            GameMode.ONLINE -> { OnlineSession.offerDraw(); showToast("Draw offer sent") }
            GameMode.ENGINE -> viewModelScope.launch {
                val r = runCatching { engine.analyse(model.fen, 10, 1, 500) }.getOrNull()
                val cp = r?.eval?.score ?: 0
                val engineSide = playerColor!!.opposite()
                val engineAdv = if (engineSide == PieceColor.WHITE) cp else -cp
                if (model.plies.size >= 30 && engineAdv < 40) finish(Outcome(null, EndReason.AGREEMENT))
                else showToast("${difficulty.title} declines the draw")
            }
        }
    }

    fun answerDraw(accept: Boolean) {
        drawOffered = false
        OnlineSession.answerDraw(accept)
        if (accept) finish(Outcome(null, EndReason.AGREEMENT))
    }

    // ---------------- online ----------------

    private fun onOnline(e: OnlineEvent) {
        when (e) {
            is OnlineEvent.Started -> startOnlineGame(e.iAmWhite, e.opponent, e.tc)
            is OnlineEvent.OpponentMove -> {
                if (mode != GameMode.ONLINE || outcome != null) return
                if (e.ply != model.plies.size) return
                if (model.sideToMove == playerColor) return
                viewPly = null
                applyMove(e.uci)
                if (playerColor == PieceColor.WHITE) blackMs = e.blackMs else whiteMs = e.whiteMs
            }
            OnlineEvent.OpponentResigned -> if (outcome == null) finish(Outcome(playerColor, EndReason.RESIGNATION))
            OnlineEvent.DrawOffered -> drawOffered = true
            OnlineEvent.DrawAccepted -> if (outcome == null) finish(Outcome(null, EndReason.AGREEMENT))
            OnlineEvent.DrawDeclined -> showToast("Draw declined")
            OnlineEvent.OpponentFlagged -> if (outcome == null && playerColor != null) {
                val loser = playerColor!!
                if ((if (loser == PieceColor.WHITE) whiteMs else blackMs) < 1500) flag(loser)
            }
            is OnlineEvent.Chat -> { chat = chat + ChatLine(false, e.from, e.text); showToast("${e.from}: ${e.text}") }
            OnlineEvent.RematchOffered -> rematchOffered = true
            OnlineEvent.RematchAccepted -> rematchOffered = false
            OnlineEvent.OpponentLeft -> if (outcome == null && mode == GameMode.ONLINE)
                finish(Outcome(playerColor, EndReason.ABANDONED)) else showToast("Opponent left the room")
            is OnlineEvent.Error -> showToast(e.message)
            is OnlineEvent.Sync -> reconcile(e)
            is OnlineEvent.OpponentConnection -> {
                opponentDisconnected = !e.connected
                if (e.connected) showToast("Opponent reconnected")
            }
        }
    }

    /** After a reconnect, catch up on moves the other side has that we missed (or send ours). */
    private fun reconcile(e: OnlineEvent.Sync) {
        if (mode != GameMode.ONLINE || outcome != null) return
        val mine = model.plies.map { it.uci }
        when {
            e.moves.size > mine.size && e.moves.take(mine.size) == mine -> {
                viewPly = null
                for (m in e.moves.drop(mine.size)) { applyMove(m) ?: break; if (outcome != null) break }
                whiteMs = e.whiteMs; blackMs = e.blackMs
                showToast("Game synced")
            }
            mine.size > e.moves.size && mine.take(e.moves.size) == e.moves -> OnlineSession.sendSync(SyncState(mine, whiteMs, blackMs))
        }
    }

    fun sendChat(text: String) {
        if (text.isBlank()) return
        OnlineSession.chat(text)
        chat = chat + ChatLine(true, Prefs.settings.value.playerName, text)
    }

    fun rematch() {
        when (mode) {
            GameMode.ENGINE -> drill?.let { startEndgameDrill(it) }
                ?: if (model.startFen != START_FEN) startEngineGame(difficulty, playerColor, timeControl, model.startFen)
                else startEngineGame(difficulty, playerColor?.opposite(), timeControl)
            GameMode.LOCAL -> startLocalGame(timeControl)
            GameMode.ONLINE -> if (rematchOffered) OnlineSession.acceptRematch() else { OnlineSession.offerRematch(); showToast("Rematch offer sent") }
        }
    }

    // ---------------- history navigation ----------------

    fun goToPly(index: Int?) {
        val n = model.plies.size
        viewPly = when {
            index == null || index >= n - 1 -> null
            index < -1 -> -1
            else -> index
        }
        selected = null; legalTargets = emptyList()
        SoundFx.play(Sfx.MOVE)
    }

    fun stepBack() { goToPly((viewPly ?: (model.plies.size - 1)) - 1) }
    fun stepForward() { viewPly?.let { goToPly(it + 1) } }

    // ---------------- finish ----------------

    private fun finish(o: Outcome) {
        if (outcome != null) return
        outcome = o
        engineJob?.cancel(); clockJob?.cancel(); clockRunning = false; engineThinking = false
        selected = null; legalTargets = emptyList()
        val me = playerColor
        when {
            o.winner == null -> SoundFx.play(Sfx.DRAW)
            me == null || o.winner == me -> SoundFx.play(Sfx.WIN)
            else -> SoundFx.play(Sfx.LOSE)
        }
        if (me != null) Prefs.updateStats {
            it.copy(played = it.played + 1,
                wins = it.wins + if (o.winner == me) 1 else 0,
                losses = it.losses + if (o.winner != null && o.winner != me) 1 else 0,
                draws = it.draws + if (o.winner == null) 1 else 0)
        }
        if (model.plies.isNotEmpty()) {
            val id = System.currentTimeMillis()
            val tags = mapOf("White" to whiteName, "Black" to blackName, "TimeControl" to timeControl.label,
                "Termination" to o.reason.label)
            SavedGames.add(SavedGame(id, id, mode.name.lowercase(), whiteName, blackName, o.resultString, o.reason.label,
                model.startFen, model.plies.map { it.uci }, model.pgn(tags, o.resultString), timeControl.label,
                me?.let { it == PieceColor.WHITE }))
            savedGameId = id
            // Rated: games vs the computer adjust the Elo for this difficulty level and format.
            if (mode == GameMode.ENGINE && me != null && model.plies.size >= 2 && rated) {
                val score = when (o.winner) { null -> 0.5; me -> 1.0; else -> 0.0 }
                ratedResult = com.vchess.app.data.Ratings.record(id, id, difficulty.level, timeControl.format, score,
                    me == PieceColor.WHITE, model.plies.size, o.reason.label)
            }
        }
        drill?.let { d ->
            val ok = if (d.goal == "win") o.winner == me else o.winner == null || o.winner == me
            drillPassed = ok
            if (ok) com.vchess.app.data.Endgames.markDone(d.id)
        }
        if (model.plies.size >= 4) com.vchess.app.data.Daily.recordActivity()
        ActiveGameStore.clear()
        bump()
    }

    fun resultTitle(): String {
        val o = outcome ?: return ""
        val me = playerColor
        drillPassed?.let { return if (it) "Drill complete!" else "Try again" }
        return when {
            o.winner == null -> "Draw"
            me == null -> "${o.winner.label()} wins!"
            o.winner == me -> "Victory!"
            else -> "Defeat"
        }
    }

    fun leaveOnline() { if (mode == GameMode.ONLINE) { OnlineSession.leave(); ActiveGameStore.clear() } }

    // ---------------- save & resume ----------------

    /** Saves the game in progress (called after every move and when the app goes to the background). */
    fun persist() {
        if (outcome != null) return
        val online = if (mode == GameMode.ONLINE) OnlineSession.resumeInfo() else null
        if (mode == GameMode.ONLINE && online == null) return
        ActiveGameStore.save(ActiveGame(mode.name, model.startFen, model.plies.map { it.uci }, whiteMs, blackMs, timeControl,
            difficulty.level, playerColor?.let { it == PieceColor.WHITE }, whiteName, blackName, rated, hintsUsed,
            System.currentTimeMillis(), online))
    }

    /** Restores a saved game; returns false if it can't be replayed. */
    fun resume(g: ActiveGame): Boolean {
        val m = ChessModel(g.startFen)
        if (g.moves.any { m.play(it) == null }) return false
        mode = runCatching { GameMode.valueOf(g.mode) }.getOrDefault(GameMode.LOCAL)
        difficulty = Difficulty.of(g.level)
        playerColor = g.playerWhite?.let { if (it) PieceColor.WHITE else PieceColor.BLACK }
        whiteName = g.whiteName; blackName = g.blackName
        reset(g.tc, g.startFen)
        model = m
        whiteMs = g.whiteMs; blackMs = g.blackMs
        rated = g.rated; hintsUsed = g.hintsUsed
        flipped = playerColor == PieceColor.BLACK
        bump()
        when (mode) {
            GameMode.ENGINE -> viewModelScope.launch { runCatching { engine.newGame() } }
            GameMode.ONLINE -> g.online?.let { OnlineSession.rejoin(it, g.tc) }
            GameMode.LOCAL -> {}
        }
        if (!timeControl.isUnlimited && m.plies.isNotEmpty()) startClock()
        maybeEngineMove()
        requestEval()
        return true
    }

    override fun onCleared() {
        engineJob?.cancel(); clockJob?.cancel(); onlineJob?.cancel()
    }
}
