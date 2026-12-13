package com.vchess.app.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import com.vchess.app.chess.ChessModel
import com.vchess.app.chess.sqIndex
import com.vchess.app.data.Prefs
import com.vchess.app.ui.board.BoardImage
import com.vchess.app.ui.board.BoardPainter
import com.vchess.app.ui.board.BoardThemes
import com.vchess.app.ui.board.PieceThemes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.asAndroidBitmap
import java.io.File

/** Share a position as a PNG picture or a whole game as an animated GIF. */
object Share {
    private fun dir(context: Context) = File(context.cacheDir, "share").apply { mkdirs() }

    suspend fun positionPng(context: Context, fen: String, flipped: Boolean, lastMove: Pair<Int, Int>? = null, caption: String? = null): File =
        withContext(Dispatchers.Default) {
            val s = Prefs.settings.value
            val bmp = BoardImage.render(BoardImage.squaresOf(fen), 1024, BoardThemes.of(s.boardTheme), PieceThemes.of(s.pieceTheme),
                flipped = flipped, lastMove = lastMove, caption = caption)
            val f = File(dir(context), "v-chess-position.png")
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            f
        }

    /**
     * Writes an animated GIF of the game (one frame per move, the final position held longer).
     * Long games are capped at [maxPlies] moves so the file stays small enough to share.
     */
    suspend fun gameGif(context: Context, startFen: String, moves: List<String>, flipped: Boolean, caption: String? = null,
                        size: Int = 480, maxPlies: Int = 160, onProgress: (Float) -> Unit = {}): File = withContext(Dispatchers.Default) {
        val s = Prefs.settings.value
        val board = BoardThemes.of(s.boardTheme); val pieces = PieceThemes.of(s.pieceTheme)
        val sprites = BoardImage.sprites(pieces, size / 8)
        val texture = BoardPainter.texture(board, size).asAndroidBitmap()
        val m = ChessModel(startFen)
        val positions = mutableListOf<Pair<Array<String?>, Pair<Int, Int>?>>(BoardImage.squaresOf(startFen) to null)
        for (uci in moves.take(maxPlies)) {
            val ply = m.play(uci) ?: break
            positions += BoardImage.squaresOf(m.fen) to (sqIndex(ply.move.from) to sqIndex(ply.move.to))
        }
        fun frame(i: Int): IntArray {
            val (sq, last) = positions[i]
            val bmp = BoardImage.render(sq, size, board, pieces, flipped = flipped, lastMove = last, caption = caption, sprites = sprites, texture = texture)
            val px = IntArray(bmp.width * bmp.height)
            bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            return px
        }
        val sample = listOf(0, positions.size / 2, positions.lastIndex).distinct().map(::frame)
        val palette = GifEncoder.palette(sample)
        val probe = BoardImage.render(positions[0].first, size, board, pieces, caption = caption, sprites = sprites, texture = texture)
        val f = File(dir(context), "v-chess-game.gif")
        f.outputStream().buffered().use { out ->
            val gif = GifEncoder(out, probe.width, probe.height, palette)
            positions.indices.forEach { i ->
                gif.addFrame(frame(i), when (i) { 0 -> 120; positions.lastIndex -> 400; else -> 90 })
                onProgress((i + 1f) / positions.size)
            }
            gif.finish()
        }
        f
    }

    fun send(context: Context, file: File, mime: String, title: String) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(i, title))
    }

    fun text(context: Context, text: String, title: String) {
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(i, title))
    }
}
