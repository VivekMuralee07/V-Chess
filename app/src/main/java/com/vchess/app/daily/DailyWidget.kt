package com.vchess.app.daily

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.vchess.app.MainActivity
import com.vchess.app.R
import com.vchess.app.chess.ChessModel
import com.vchess.app.data.Daily
import com.vchess.app.data.Prefs
import com.vchess.app.ui.board.BoardImage
import com.vchess.app.ui.board.BoardThemes
import com.vchess.app.ui.board.PieceThemes
import io.github.alluhemanth.chess.core.piece.PieceColor

/** Home-screen widget: today's puzzle (offline puzzle of the day) and the day streak. */
class DailyWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        Thread {
            try { ids.forEach { manager.updateAppWidget(it, views(context)) } } finally { pending.finish() }
        }.start()
    }

    companion object {
        const val EXTRA_OPEN = "vchess.open"
        const val OPEN_POTD = "potd"

        fun openIntent(context: Context, requestCode: Int): PendingIntent {
            val i = Intent(context, MainActivity::class.java).putExtra(EXTRA_OPEN, OPEN_POTD)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            return PendingIntent.getActivity(context, requestCode, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        /** The position the solver sees: the puzzle FEN after the opponent's setup move. */
        fun puzzlePosition(): Pair<String, Boolean>? {
            val p = Daily.puzzleOfTheDay() ?: return null
            val m = ChessModel(p.fen)
            p.moveList.firstOrNull()?.takeIf { it != "--" }?.let { m.play(it) }
            return m.fen to (m.sideToMove == PieceColor.WHITE)
        }

        fun views(context: Context): RemoteViews {
            val v = RemoteViews(context.packageName, R.layout.widget_daily)
            puzzlePosition()?.let { (fen, white) ->
                val s = Prefs.settings.value
                val bmp = BoardImage.render(BoardImage.squaresOf(fen), 360, BoardThemes.of(s.boardTheme), PieceThemes.of(s.pieceTheme),
                    flipped = !white, coords = false)
                v.setImageViewBitmap(R.id.widget_board, bmp)
                v.setContentDescription(R.id.widget_board, "Puzzle of the day, ${if (white) "White" else "Black"} to move")
                v.setTextViewText(R.id.widget_title, "Puzzle of the day · ${if (white) "White" else "Black"} to move")
            }
            val streak = Daily.currentStreak
            v.setTextViewText(R.id.widget_streak, when {
                Daily.activeToday -> "🔥 $streak-day streak · done for today"
                streak > 0 -> "🔥 $streak-day streak · keep it going!"
                else -> "Solve it to start a streak"
            })
            v.setOnClickPendingIntent(R.id.widget_root, openIntent(context, 7))
            return v
        }

        /** Refreshes every placed widget (after the streak or the day changes). */
        fun refresh(context: Context) {
            val mgr = AppWidgetManager.getInstance(context) ?: return
            val ids = runCatching { mgr.getAppWidgetIds(ComponentName(context, DailyWidget::class.java)) }.getOrNull() ?: return
            if (ids.isEmpty()) return
            Thread { runCatching { ids.forEach { mgr.updateAppWidget(it, views(context)) } } }.start()
        }
    }
}
