package com.vchess.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.chess.ChessModel
import com.vchess.app.chess.formatClock
import com.vchess.app.chess.sqIndex
import com.vchess.app.data.Prefs
import com.vchess.app.online.OnlineSession
import com.vchess.app.ui.board.BoardThemes
import com.vchess.app.ui.board.ChessBoard
import com.vchess.app.ui.board.PieceThemes
import com.vchess.app.ui.components.GlassCard
import com.vchess.app.ui.components.PieceIcon
import com.vchess.app.ui.theme.VColors
import io.github.alluhemanth.chess.core.piece.PieceColor
import kotlinx.coroutines.delay

/** Watch a live public game: moves arrive in real time; spectators cannot interact. */
@Composable
fun SpectateScreen(onBack: () -> Unit) {
    val st by OnlineSession.spectate.collectAsState()
    val settings by Prefs.settings.collectAsState()
    var flipped by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(500) } }

    ScreenScaffold("Watching live", { OnlineSession.stopWatching(); onBack() }, actions = {
        IconButton(onClick = { flipped = !flipped }) { Icon(Icons.Filled.SwapVert, "Flip board", tint = VColors.Text) }
    }) {
        val s = st
        if (s == null) { Text("Not watching a game.", color = VColors.TextDim); return@ScreenScaffold }
        val model = remember(s.moves) { ChessModel().also { m -> s.moves.forEach { m.play(it) } } }
        val outcome = model.outcome()
        val whiteToMove = model.sideToMove == PieceColor.WHITE
        val running = s.synced && s.ended == null && outcome == null && s.moves.size >= 2 && s.clockAt > 0
        fun clock(white: Boolean): String? {
            if (s.tc == null || s.tc.isUnlimited || s.clockAt == 0L) return null
            val base = if (white) s.whiteMs else s.blackMs
            val elapsed = if (running && white == whiteToMove) now - s.clockAt else 0
            return formatClock((base - elapsed).coerceAtLeast(0))
        }
        SpectatorStrip(if (flipped) s.white else s.black, !flipped, clock(flipped), (flipped == whiteToMove) && running)
        Spacer(Modifier.height(6.dp))
        ChessBoard(model.pieces(), flipped = flipped, boardTheme = BoardThemes.of(settings.boardTheme), pieceTheme = PieceThemes.of(settings.pieceTheme),
            lastMove = model.lastPly?.let { sqIndex(it.move.from) to sqIndex(it.move.to) },
            checkSquare = if (model.isInCheck()) model.kingIndex(model.sideToMove) else null,
            showCoords = settings.showCoords, interactive = false)
        Spacer(Modifier.height(6.dp))
        SpectatorStrip(if (flipped) s.black else s.white, flipped, clock(!flipped), (!flipped == whiteToMove) && running)
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                when {
                    !s.synced && s.ended == null -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp))
                        Text("Connecting to the game…", color = VColors.Text)
                    }
                    s.ended != null -> Text(s.ended, color = VColors.Gold, fontWeight = FontWeight.Bold)
                    outcome != null -> Text("${outcome.resultString} · ${outcome.reason.label}", color = VColors.Gold, fontWeight = FontWeight.Bold)
                    else -> Text("${if (whiteToMove) s.white else s.black} to move · move ${s.moves.size / 2 + 1}", color = VColors.Text)
                }
                if (s.moves.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    val sans = remember(s.moves) { ChessModel().let { m -> s.moves.mapNotNull { u -> val san = m.sanOf(u); m.play(u); san } } }
                    Text(sans.chunked(2).mapIndexed { i, p -> "${i + 1}. ${p.joinToString(" ")}" }.takeLast(8).joinToString("  "),
                        color = VColors.TextDim, fontSize = 12.sp)
                }
                Spacer(Modifier.height(6.dp))
                Text("You are watching — the players can't see spectators.", color = VColors.TextDim, fontSize = 11.sp)
            }
        }
        BottomSpacer()
    }
}

@Composable
private fun SpectatorStrip(name: String, white: Boolean, clock: String?, active: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        PieceIcon(if (white) "wK" else "bK", 26.dp)
        Spacer(Modifier.width(8.dp))
        Text(name, color = VColors.Text, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        clock?.let { Text(it, color = if (active) VColors.Gold else VColors.TextDim, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 18.sp) }
    }
}
