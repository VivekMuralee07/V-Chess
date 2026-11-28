package com.vchess.app.chess

import kotlinx.serialization.Serializable

enum class GameFormat(val title: String, val subtitle: String) {
    BULLET("Bullet", "Under 3 minutes — pure reflexes"),
    BLITZ("Blitz", "3–8 minutes — fast & tactical"),
    RAPID("Rapid", "10–25 minutes — balanced play"),
    CLASSICAL("Classical", "30+ minutes — deep thinking"),
    UNLIMITED("Casual", "No clock"),
}

/** Base time + Fischer increment, in seconds. */
@Serializable
data class TimeControl(val baseSeconds: Int, val incrementSeconds: Int) {
    val isUnlimited get() = baseSeconds <= 0
    val label: String get() = if (isUnlimited) "∞" else {
        val m = baseSeconds / 60; val s = baseSeconds % 60
        val base = if (s == 0) "$m" else if (m == 0) "${s}s" else "$m:${"%02d".format(s)}"
        "$base + $incrementSeconds"
    }
    val format: GameFormat get() {
        if (isUnlimited) return GameFormat.UNLIMITED
        // FIDE/online convention: estimated duration = base + 40 * increment
        val est = baseSeconds + 40 * incrementSeconds
        return when {
            est < 180 -> GameFormat.BULLET
            est < 480 -> GameFormat.BLITZ
            est < 1500 -> GameFormat.RAPID
            else -> GameFormat.CLASSICAL
        }
    }

    companion object {
        val UNLIMITED = TimeControl(0, 0)
        val presets: Map<GameFormat, List<TimeControl>> = linkedMapOf(
            GameFormat.BULLET to listOf(TimeControl(30, 0), TimeControl(60, 0), TimeControl(60, 1), TimeControl(120, 1)),
            GameFormat.BLITZ to listOf(TimeControl(180, 0), TimeControl(180, 2), TimeControl(300, 0), TimeControl(300, 3)),
            GameFormat.RAPID to listOf(TimeControl(600, 0), TimeControl(600, 5), TimeControl(900, 10), TimeControl(1200, 0)),
            GameFormat.CLASSICAL to listOf(TimeControl(1800, 0), TimeControl(1800, 20), TimeControl(2700, 15), TimeControl(3600, 30)),
            GameFormat.UNLIMITED to listOf(UNLIMITED),
        )
    }
}

fun formatClock(ms: Long): String {
    if (ms <= 0) return "0:00"
    val totalSec = ms / 1000
    val h = totalSec / 3600; val m = (totalSec % 3600) / 60; val s = totalSec % 60
    return when {
        h > 0 -> "%d:%02d:%02d".format(h, m, s)
        ms < 10_000 -> "%d:%02d.%d".format(m, s, (ms % 1000) / 100)
        else -> "%d:%02d".format(m, s)
    }
}
