package com.vchess.app.ui.board

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import com.vchess.app.chess.ChessModel
import com.vchess.app.chess.code

/**
 * Renders a chess position to an Android [Bitmap] without Compose UI: used by the share
 * sheet (PNG / animated GIF) and by the home-screen widget.
 */
object BoardImage {
    /** Piece code (e.g. "wK") per square index 0..63 (a1 = 0, h8 = 63). */
    fun squaresOf(fen: String): Array<String?> {
        val m = ChessModel(fen)
        val out = arrayOfNulls<String>(64)
        for (i in 0 until 64) out[i] = m.pieceAt(i)?.code()
        return out
    }

    /**
     * @param lastMove from/to squares to highlight, [caption] an optional footer line.
     */
    fun render(
        squares: Array<String?>, sizePx: Int, boardTheme: BoardTheme, pieceTheme: PieceTheme,
        flipped: Boolean = false, lastMove: Pair<Int, Int>? = null, coords: Boolean = true, caption: String? = null,
        sprites: Map<String, Bitmap>? = null, texture: Bitmap? = null,
    ): Bitmap {
        val footer = if (caption != null) (sizePx * 0.09f).toInt() else 0
        val bmp = Bitmap.createBitmap(sizePx, sizePx + footer, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val tex = texture ?: BoardPainter.texture(boardTheme, sizePx).asAndroidBitmap()
        c.drawBitmap(tex, null, Rect(0, 0, sizePx, sizePx), Paint(Paint.FILTER_BITMAP_FLAG))
        val sq = sizePx / 8f
        fun rectOf(i: Int): RectF {
            val file = i % 8; val rank = i / 8
            val col = if (flipped) 7 - file else file
            val row = if (flipped) rank else 7 - rank
            return RectF(col * sq, row * sq, (col + 1) * sq, (row + 1) * sq)
        }
        lastMove?.let { (f, t) ->
            val p = Paint().apply { color = 0x66F6E05E }
            c.drawRect(rectOf(f), p); c.drawRect(rectOf(t), p)
        }
        if (coords) {
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = sq * 0.2f; typeface = Typeface.DEFAULT_BOLD }
            for (k in 0 until 8) {
                val fileIdx = if (flipped) 7 - k else k
                val rankIdx = if (flipped) k else 7 - k
                // File letters along the bottom row, rank numbers along the left column.
                val bottom = rectOf(if (flipped) fileIdx + 56 else fileIdx)
                tp.color = (if ((fileIdx + (if (flipped) 7 else 0)) % 2 == 0) boardTheme.coordLight else boardTheme.coordDark).toArgb()
                c.drawText(('a' + fileIdx).toString(), bottom.right - sq * 0.17f, bottom.bottom - sq * 0.06f, tp)
                val left = rectOf(rankIdx * 8 + (if (flipped) 7 else 0))
                tp.color = (if ((rankIdx + (if (flipped) 7 else 0)) % 2 == 0) boardTheme.coordLight else boardTheme.coordDark).toArgb()
                c.drawText((rankIdx + 1).toString(), left.left + sq * 0.05f, left.top + sq * 0.22f, tp)
            }
        }
        val pieceSize = sq.toInt().coerceAtLeast(8)
        val cache = HashMap<String, Bitmap>()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for (i in 0 until 64) {
            val code = squares[i] ?: continue
            val sprite = sprites?.get(code) ?: cache.getOrPut(code) { PieceSprites.render(code, pieceSize, pieceTheme).asAndroidBitmap() }
            c.drawBitmap(sprite, null, rectOf(i), paint)
        }
        if (caption != null) {
            c.drawRect(0f, sizePx.toFloat(), sizePx.toFloat(), (sizePx + footer).toFloat(), Paint().apply { color = 0xFF14161C.toInt() })
            val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF2F2F2.toInt(); textSize = footer * 0.42f; typeface = Typeface.DEFAULT_BOLD }
            c.drawText("V-Chess", footer * 0.35f, sizePx + footer * 0.64f, tp)
            tp.typeface = Typeface.DEFAULT; tp.color = 0xFFB8BCC6.toInt()
            val w = tp.measureText(caption)
            c.drawText(caption, sizePx - footer * 0.35f - w, sizePx + footer * 0.64f, tp)
        }
        return bmp
    }

    /** Pre-renders the 12 sprites once (for multi-frame GIFs). */
    fun sprites(pieceTheme: PieceTheme, sizePx: Int): Map<String, Bitmap> =
        PieceSprites.CODES.associateWith { PieceSprites.render(it, sizePx, pieceTheme).asAndroidBitmap() }
}
