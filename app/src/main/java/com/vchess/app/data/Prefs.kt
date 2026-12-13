package com.vchess.app.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class Settings(
    val playerName: String = "Player",
    val sound: Boolean = true,
    val haptics: Boolean = true,
    val boardTheme: String = "walnut",
    val pieceTheme: String = "chessnut",
    val showCoords: Boolean = true,
    val showLegal: Boolean = true,
    val showLastMove: Boolean = true,
    val autoQueen: Boolean = false,
    val animSpeed: Float = 1f,
    val claudeApiKey: String = "",
    val brokerUrl: String = "",
    val autoUpdateCheck: Boolean = true,
    val analysisDepth: Int = 14,
    val engineLevel: Int = 5,
    val showEvalBar: Boolean = true,
    val themeMode: String = "system",      // system | light | dark
    val avatarEmoji: String = "♞",
    val avatarColor: Int = 0,
    val premoves: Boolean = true,
    val confirmMoves: Boolean = false,
    /** Extra text scaling on top of the system font size (1.0, 1.15, 1.3). */
    val textScale: Float = 1f,
    /** Bolder, higher-contrast board and pieces. */
    val highContrast: Boolean = false,
)

data class Stats(
    val played: Int = 0, val wins: Int = 0, val losses: Int = 0, val draws: Int = 0,
    val puzzleRating: Int = 1200, val puzzlesSolved: Int = 0, val puzzleStreak: Int = 0, val bestStreak: Int = 0,
)

object Prefs {
    private lateinit var sp: SharedPreferences
    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings
    private val _stats = MutableStateFlow(Stats())
    val stats: StateFlow<Stats> = _stats

    fun init(context: Context) {
        sp = context.getSharedPreferences("vchess", Context.MODE_PRIVATE)
        _settings.value = Settings(
            playerName = sp.getString("playerName", "Player")!!,
            sound = sp.getBoolean("sound", true),
            haptics = sp.getBoolean("haptics", true),
            boardTheme = sp.getString("boardTheme", "walnut")!!,
            pieceTheme = sp.getString("pieceTheme", "chessnut")!!,
            showCoords = sp.getBoolean("showCoords", true),
            showLegal = sp.getBoolean("showLegal", true),
            showLastMove = sp.getBoolean("showLastMove", true),
            autoQueen = sp.getBoolean("autoQueen", false),
            animSpeed = sp.getFloat("animSpeed", 1f),
            claudeApiKey = sp.getString("claudeApiKey", "")!!,
            brokerUrl = sp.getString("brokerUrl", "")!!,
            autoUpdateCheck = sp.getBoolean("autoUpdateCheck", true),
            analysisDepth = sp.getInt("analysisDepth", 14),
            engineLevel = sp.getInt("engineLevel", 5),
            showEvalBar = sp.getBoolean("showEvalBar", true),
            themeMode = sp.getString("themeMode", "system")!!,
            avatarEmoji = sp.getString("avatarEmoji", "♞")!!,
            avatarColor = sp.getInt("avatarColor", 0),
            premoves = sp.getBoolean("premoves", true),
            confirmMoves = sp.getBoolean("confirmMoves", false),
            textScale = sp.getFloat("textScale", 1f),
            highContrast = sp.getBoolean("highContrast", false),
        )
        _stats.value = Stats(
            sp.getInt("played", 0), sp.getInt("wins", 0), sp.getInt("losses", 0), sp.getInt("draws", 0),
            sp.getInt("puzzleRating", 1200), sp.getInt("puzzlesSolved", 0), sp.getInt("puzzleStreak", 0), sp.getInt("bestStreak", 0),
        )
    }

    fun update(f: (Settings) -> Settings) {
        val s = f(_settings.value); _settings.value = s
        sp.edit().putString("playerName", s.playerName).putBoolean("sound", s.sound).putBoolean("haptics", s.haptics)
            .putString("boardTheme", s.boardTheme).putString("pieceTheme", s.pieceTheme).putBoolean("showCoords", s.showCoords)
            .putBoolean("showLegal", s.showLegal).putBoolean("showLastMove", s.showLastMove).putBoolean("autoQueen", s.autoQueen)
            .putFloat("animSpeed", s.animSpeed).putString("claudeApiKey", s.claudeApiKey).putString("brokerUrl", s.brokerUrl)
            .putBoolean("autoUpdateCheck", s.autoUpdateCheck).putInt("analysisDepth", s.analysisDepth).putInt("engineLevel", s.engineLevel)
            .putBoolean("showEvalBar", s.showEvalBar)
            .putString("themeMode", s.themeMode).putString("avatarEmoji", s.avatarEmoji).putInt("avatarColor", s.avatarColor)
            .putBoolean("premoves", s.premoves).putBoolean("confirmMoves", s.confirmMoves)
            .putFloat("textScale", s.textScale).putBoolean("highContrast", s.highContrast)
            .apply()
    }

    fun updateStats(f: (Stats) -> Stats) {
        val s = f(_stats.value); _stats.value = s
        sp.edit().putInt("played", s.played).putInt("wins", s.wins).putInt("losses", s.losses).putInt("draws", s.draws)
            .putInt("puzzleRating", s.puzzleRating).putInt("puzzlesSolved", s.puzzlesSolved)
            .putInt("puzzleStreak", s.puzzleStreak).putInt("bestStreak", s.bestStreak).apply()
    }

    fun solvedPuzzles(): Set<String> = sp.getStringSet("solvedIds", emptySet())!!
    fun markSolved(id: String) { sp.edit().putStringSet("solvedIds", solvedPuzzles() + id).apply() }
    fun getString(key: String): String? = sp.getString(key, null)
    fun putString(key: String, v: String) { sp.edit().putString(key, v).apply() }
}
