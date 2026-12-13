package com.vchess.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Share
import kotlinx.coroutines.launch
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.chess.EditorPosition
import com.vchess.app.chess.START_FEN
import com.vchess.app.data.Prefs
import com.vchess.app.ui.board.BoardThemes
import com.vchess.app.ui.board.ChessBoard
import com.vchess.app.ui.board.PieceThemes
import com.vchess.app.ui.components.GlowButton
import com.vchess.app.ui.components.PieceIcon
import com.vchess.app.ui.theme.VColors
import io.github.alluhemanth.chess.core.piece.Piece
import io.github.alluhemanth.chess.core.piece.PieceColor
import io.github.alluhemanth.chess.core.piece.PieceType

fun pieceOfCode(code: String?): Piece? {
    if (code == null || code.length < 2) return null
    val color = if (code[0] == 'w') PieceColor.WHITE else PieceColor.BLACK
    val type = when (code[1].uppercaseChar()) { 'K' -> PieceType.KING; 'Q' -> PieceType.QUEEN; 'R' -> PieceType.ROOK; 'B' -> PieceType.BISHOP; 'N' -> PieceType.KNIGHT; else -> PieceType.PAWN }
    return Piece(type, color)
}

private val names = mapOf('K' to "king", 'Q' to "queen", 'R' to "rook", 'B' to "bishop", 'N' to "knight", 'P' to "pawn")

/** Set up any position, then analyse it with Stockfish or play it against a bot. */
@Composable
fun BoardEditorScreen(onBack: () -> Unit, analyse: (String) -> Unit, play: (fen: String, color: String) -> Unit) {
    val settings by Prefs.settings.collectAsState()
    var current by androidx.compose.runtime.remember { mutableStateOf(EditorPosition.START) }
    var brush by rememberSaveable { mutableStateOf<String?>("wQ") }
    var flipped by rememberSaveable { mutableStateOf(false) }
    var fenText by rememberSaveable { mutableStateOf(START_FEN) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun set(p: EditorPosition) { current = p; fenText = p.toFen() }

    ScreenScaffold("Board editor", onBack, actions = {
        IconButton(onClick = { flipped = !flipped }) { Icon(Icons.Filled.SwapVert, "Flip board", tint = VColors.TextDim) }
        IconButton(onClick = {
            if (current.problem() == null) scope.launch {
                val f = com.vchess.app.share.Share.positionPng(context, current.toFen(), flipped, caption = if (current.whiteToMove) "White to move" else "Black to move")
                com.vchess.app.share.Share.send(context, f, "image/png", "Share position")
            }
        }) { Icon(androidx.compose.material.icons.Icons.Filled.Share, "Share position as image", tint = VColors.TextDim) }
    }) {
        val board = Array(64) { pieceOfCode(current.squares[it]) }
        ChessBoard(board, flipped = flipped, boardTheme = BoardThemes.of(settings.boardTheme), pieceTheme = PieceThemes.of(settings.pieceTheme),
            showCoords = true, animMs = 0, onSquareTap = { sq -> set(current.put(sq, brush)) })
        Spacer(Modifier.height(10.dp))
        Text("Tap a piece below, then tap squares to place it (tap again to remove).", color = VColors.TextDim, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        listOf("w", "b").forEach { c ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                "KQRBNP".forEach { t ->
                    val code = "$c$t"
                    PaletteCell(brush == code, Modifier.weight(1f), "${if (c == "w") "White" else "Black"} ${names[t]}", onClick = { brush = code }) {
                        PieceIcon(code, 34.dp)
                    }
                }
                PaletteCell(brush == null && c == "w", Modifier.weight(1f), "Eraser", visible = c == "w", onClick = { brush = null }) {
                    Icon(Icons.Filled.Delete, null, tint = VColors.TextDim)
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(VColors.SurfaceHi).padding(3.dp)) {
            listOf(true to "White to move", false to "Black to move").forEach { (w, label) ->
                val sel = current.whiteToMove == w
                Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (sel) VColors.Surface else Color.Transparent)
                    .clickable { set(current.copy(whiteToMove = w)) }.padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                    Text(label, color = if (sel) VColors.Text else VColors.TextDim, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal, fontSize = 13.sp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlowButton("Start position", Modifier.weight(1f), brush = VColors.neutralBrush, textColor = VColors.Text) { set(EditorPosition.START) }
            GlowButton("Clear board", Modifier.weight(1f), brush = VColors.neutralBrush, textColor = VColors.Text) { set(EditorPosition.EMPTY) }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(fenText, { t -> fenText = t; EditorPosition.fromFen(t.trim())?.let { current = it } }, Modifier.fillMaxWidth(),
            label = { Text("FEN") }, singleLine = true, textStyle = androidx.compose.ui.text.TextStyle(fontSize = 12.sp, color = VColors.Text))
        val problem = current.problem()
        Text(problem ?: "Position is legal.", color = if (problem == null) VColors.Good else VColors.Bad, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlowButton("Analyze", Modifier.weight(1f), enabled = problem == null) { analyse(current.toFen()) }
            GlowButton("Play vs computer", Modifier.weight(1f), enabled = problem == null, brush = VColors.tealBrush, textColor = VColors.Text) {
                play(current.toFen(), if (current.whiteToMove) "white" else "black")
            }
        }
        BottomSpacer()
    }
}

@Composable
private fun PaletteCell(selected: Boolean, modifier: Modifier, label: String, visible: Boolean = true, onClick: () -> Unit, content: @Composable () -> Unit) {
    if (!visible) { Spacer(modifier.height(44.dp)); return }
    Box(modifier.height(44.dp).clip(RoundedCornerShape(10.dp)).background(if (selected) VColors.AccentSoft else VColors.SurfaceHi)
        .border(1.5.dp, if (selected) VColors.Accent else VColors.Outline, RoundedCornerShape(10.dp)).clickable(onClick = onClick)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) { content() }
}
