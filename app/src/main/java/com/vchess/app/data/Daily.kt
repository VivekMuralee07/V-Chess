package com.vchess.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vchess.app.puzzles.Puzzle
import com.vchess.app.puzzles.PuzzleRepository

/**
 * Daily habit tracking: the day streak (a day counts when you solve a puzzle, finish a game
 * or complete a training drill), the Puzzle Rush best score, the daily reminder settings and
 * the offline "puzzle of the day".
 */
object Daily {
    private var sp: SharedPreferences? = null

    var streak by mutableIntStateOf(0); private set
    var bestStreak by mutableIntStateOf(0); private set
    var lastDay by mutableStateOf(-1L); private set
    var rushBest by mutableIntStateOf(0); private set
    var reminder by mutableStateOf(false); private set
    var reminderHour by mutableIntStateOf(19); private set

    /** Hook for the widget/reminder: called after the streak changes. */
    var onChanged: (() -> Unit)? = null

    fun today(): Long = System.currentTimeMillis().let { (it + java.util.TimeZone.getDefault().getOffset(it)) / 86_400_000L }

    fun init(context: Context) {
        val p = context.getSharedPreferences("daily", Context.MODE_PRIVATE)
        sp = p
        streak = p.getInt("streak", 0); bestStreak = p.getInt("bestStreak", 0); lastDay = p.getLong("lastDay", -1L)
        rushBest = p.getInt("rushBest", 0); reminder = p.getBoolean("reminder", false); reminderHour = p.getInt("reminderHour", 19)
    }

    /** The streak as it stands today: it is broken once a whole day passes without activity. */
    val currentStreak: Int get() = if (lastDay >= today() - 1) streak else 0
    val activeToday: Boolean get() = lastDay == today()

    fun recordActivity(day: Long = today()) {
        if (lastDay == day) return
        streak = if (lastDay == day - 1) streak + 1 else 1
        bestStreak = maxOf(bestStreak, streak)
        lastDay = day
        save(); onChanged?.invoke()
    }

    /** Returns true for a new best. */
    fun recordRush(score: Int): Boolean {
        if (score <= rushBest) return false
        rushBest = score; save(); return true
    }

    fun setReminder(on: Boolean, hour: Int = reminderHour) { reminder = on; reminderHour = hour.coerceIn(0, 23); save() }

    /** The same puzzle for everyone all day, picked from the bundled set (works offline). */
    fun puzzleOfTheDay(day: Long = today()): Puzzle? {
        val pool = PuzzleRepository.all.filter { it.rating in 1000..2000 }.ifEmpty { PuzzleRepository.all }
        if (pool.isEmpty()) return null
        val sorted = pool.sortedBy { it.id }
        return sorted[((day * 2654435761L) % sorted.size).toInt().let { if (it < 0) it + sorted.size else it }]
    }

    internal fun restore(streak: Int, best: Int, last: Long, rush: Int) {
        this.streak = streak; bestStreak = best; lastDay = last; rushBest = maxOf(rushBest, rush); save()
    }

    internal fun resetForTests() { streak = 0; bestStreak = 0; lastDay = -1; rushBest = 0; reminder = false; reminderHour = 19 }

    private fun save() {
        sp?.edit()?.putInt("streak", streak)?.putInt("bestStreak", bestStreak)?.putLong("lastDay", lastDay)
            ?.putInt("rushBest", rushBest)?.putBoolean("reminder", reminder)?.putInt("reminderHour", reminderHour)?.apply()
    }
}
