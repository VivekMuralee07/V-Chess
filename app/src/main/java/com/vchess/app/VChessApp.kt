package com.vchess.app

import android.app.Application
import com.vchess.app.audio.SoundFx
import com.vchess.app.data.Prefs
import com.vchess.app.data.SavedGames
import com.vchess.app.puzzles.PuzzleRepository

class VChessApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        SavedGames.init(this)
        PuzzleRepository.init(this)
        SoundFx.init(this)
    }
}
