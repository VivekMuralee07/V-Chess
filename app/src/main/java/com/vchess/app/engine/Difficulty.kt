package com.vchess.app.engine

/**
 * Ten engine personalities. The weak levels use Stockfish MultiPV and deliberately
 * pick slightly inferior moves (bounded by [maxLossCp]) so they play like humans,
 * since Stockfish's own UCI_Elo floor is ~1320.
 */
enum class Difficulty(
    val level: Int,
    val title: String,
    val elo: Int,
    val emoji: String,
    val depth: Int = 0,
    val movetimeMs: Long = 0,
    val skill: Int = 20,
    val limitElo: Int = 0,
    val multiPv: Int = 1,
    val maxLossCp: Int = 0,
    val blunderChance: Double = 0.0,
) {
    NOVICE(1, "Novice", 400, "🐣", depth = 1, skill = 0, multiPv = 6, maxLossCp = 600, blunderChance = 0.35),
    BEGINNER(2, "Beginner", 700, "🌱", depth = 2, skill = 0, multiPv = 5, maxLossCp = 300, blunderChance = 0.2),
    CASUAL(3, "Casual", 1000, "☕", depth = 4, skill = 1, multiPv = 4, maxLossCp = 150, blunderChance = 0.1),
    CLUB(4, "Club Player", 1350, "♟", movetimeMs = 250, limitElo = 1350),
    INTERMEDIATE(5, "Intermediate", 1600, "🎯", movetimeMs = 350, limitElo = 1600),
    ADVANCED(6, "Advanced", 1900, "⚔", movetimeMs = 500, limitElo = 1900),
    EXPERT(7, "Expert", 2200, "🔥", movetimeMs = 700, limitElo = 2200),
    MASTER(8, "Master", 2500, "🧠", movetimeMs = 900, limitElo = 2500),
    GRANDMASTER(9, "Grandmaster", 2850, "👑", movetimeMs = 1200, limitElo = 2850),
    STOCKFISH(10, "Stockfish Max", 3500, "🐟", movetimeMs = 2000);

    companion object { fun of(level: Int) = entries.firstOrNull { it.level == level } ?: INTERMEDIATE }
}
