package com.vchess.app

import android.app.Application
import com.vchess.app.audio.SoundFx
import com.vchess.app.data.Prefs
import com.vchess.app.data.SavedGames
import com.vchess.app.data.Ratings
import com.vchess.app.puzzles.PuzzleRepository
import com.vchess.app.ui.board.BoardPainter
import com.vchess.app.ui.board.BoardThemes
import com.vchess.app.ui.board.PieceSprites
import com.vchess.app.ui.board.PieceThemes

class VChessApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        SavedGames.init(this)
        Ratings.init(this)   // after SavedGames: first run backfills from saved games
        com.vchess.app.data.ActiveGameStore.init(this)
        com.vchess.app.chess.OpeningBook.init(this)
        com.vchess.app.chess.OpeningLibrary.init(this)
        PuzzleRepository.init(this)
        com.vchess.app.data.Endgames.init(this)
        com.vchess.app.data.Repertoire.init(this)
        com.vchess.app.data.Daily.init(this)
        com.vchess.app.data.Daily.onChanged = { com.vchess.app.daily.DailyWidget.refresh(this) }
        if (com.vchess.app.data.Daily.reminder) runCatching { com.vchess.app.daily.Reminders.schedule(this) }
        // Downloads Stockfish's networks on first launch (only where the native engine exists).
        com.vchess.app.engine.EngineNets.init(this, autoDownload = com.vchess.app.engine.StockfishBridge.available)
        SoundFx.init(this)
        warmUpGraphics()
    }

    /** Starts rendering the board texture and piece sprites in the background at launch. */
    private fun warmUpGraphics() {
        val s = Prefs.settings.value
        val dm = resources.displayMetrics
        val shortSide = minOf(dm.widthPixels, dm.heightPixels)
        BoardPainter.configure(shortSide)
        PieceSprites.configure(shortSide)
        PieceSprites.attach(this)
        BoardPainter.prepare(BoardThemes.of(s.boardTheme))
        val pieces = PieceThemes.of(s.pieceTheme)
        PieceSprites.prepare(pieces, shadow = true)
        PieceSprites.prepare(pieces, shadow = false)
        // Icon themes used by the home screen and menus.
        PieceSprites.prepare(PieceThemes.of("classic"), shadow = false)
        PieceSprites.prepare(PieceThemes.of("royal"), shadow = false)
    }
}
