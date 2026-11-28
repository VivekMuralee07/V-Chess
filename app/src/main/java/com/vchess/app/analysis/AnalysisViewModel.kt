package com.vchess.app.analysis

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.vchess.app.audio.Sfx
import com.vchess.app.audio.SoundFx
import com.vchess.app.chess.ChessModel
import com.vchess.app.data.Prefs
import com.vchess.app.data.SavedGame
import com.vchess.app.data.SavedGames
import com.vchess.app.engine.Engines
import com.vchess.app.engine.FallbackEngine
import com.vchess.app.engine.StockfishBridge
import io.github.alluhemanth.chess.core.piece.PieceColor
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AnalysisViewModel(app: Application) : AndroidViewModel(app) {
    var game by mutableStateOf<SavedGame?>(null); private set
    var model by mutableStateOf(ChessModel()); private set
    var review by mutableStateOf<GameReview?>(null); private set
    var progress by mutableStateOf(0f); private set
    var current by mutableStateOf(-1); private set   // ply index; -1 = start
    var coachText by mutableStateOf<String?>(null); private set
    var coachLoading by mutableStateOf(false); private set
    var flipped by mutableStateOf(false)
    private var job: Job? = null

    fun load(id: Long) {
        if (game?.id == id) return
        val g = SavedGames.byId(id) ?: return
        game = g
        flipped = g.playerIsWhite == false
        review = null; coachText = null; progress = 0f
        job?.cancel()
        job = viewModelScope.launch {
            // Replaying moves with chess-core is CPU-heavy: keep it off the UI thread.
            val m = withContext(Dispatchers.Default) { ChessModel(g.startFen).also { cm -> g.moves.forEach { cm.play(it) } } }
            model = m
            current = m.plies.size - 1
            val engine = if (StockfishBridge.available) Engines.get(getApplication()) else FallbackEngine()
            review = runCatching { GameAnalyzer(engine).analyse(m, Prefs.settings.value.analysisDepth) { progress = it } }
                .getOrElse { GameAnalyzer(FallbackEngine()).analyse(m, 2) { progress = it } }
            SoundFx.play(Sfx.CORRECT)
        }
    }

    fun goTo(i: Int) {
        val n = model.plies.size
        val c = i.coerceIn(-1, n - 1)
        if (c != current) { current = c; SoundFx.play(Sfx.MOVE) }
    }

    fun askCoach() {
        val r = review ?: return
        val g = game ?: return
        coachLoading = true
        viewModelScope.launch {
            val color = g.playerIsWhite?.let { if (it) PieceColor.WHITE else PieceColor.BLACK }
            coachText = AiCoach.coach(Prefs.settings.value.claudeApiKey, r, g.pgn, color)
            coachLoading = false
        }
    }
}
