package com.vchess.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.chess.sqIndex
import com.vchess.app.data.Prefs
import com.vchess.app.puzzles.PUZZLE_THEMES
import com.vchess.app.puzzles.PuzzleRepository
import com.vchess.app.puzzles.PuzzleState
import com.vchess.app.puzzles.PuzzleViewModel
import com.vchess.app.ui.board.BoardThemes
import com.vchess.app.ui.board.ChessBoard
import com.vchess.app.ui.board.PieceThemes
import com.vchess.app.ui.components.Confetti
import com.vchess.app.ui.components.GlassCard
import com.vchess.app.ui.components.GlowButton
import com.vchess.app.ui.components.PieceIcon
import com.vchess.app.ui.theme.VColors
import io.github.alluhemanth.chess.core.piece.PieceColor
import io.github.alluhemanth.chess.core.piece.PieceType

@Composable
fun PuzzleScreen(vm: PuzzleViewModel, onBack: () -> Unit) {
    val settings by Prefs.settings.collectAsState()
    val stats by Prefs.stats.collectAsState()
    var importMsg by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.import(uri) { n -> importMsg = if (n > 0) "Imported $n puzzles" else "No puzzles found in that file" }
    }
    Box(Modifier.fillMaxSize()) {
        ScreenScaffold("Puzzles", onBack, actions = {
            IconButton(onClick = { picker.launch(arrayOf("text/*", "application/json", "application/octet-stream", "*/*")) }) {
                Icon(Icons.Filled.FileOpen, "Import puzzles", tint = VColors.Text)
            }
        }) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatPill("Rating", stats.puzzleRating.toString(), VColors.Gold, Modifier.weight(1f), vm.ratingDelta)
                StatPill("Streak", "🔥 ${stats.puzzleStreak}", VColors.Amber, Modifier.weight(1f))
                StatPill("Solved", stats.puzzlesSolved.toString(), VColors.Teal, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(PUZZLE_THEMES.entries.toList()) { (id, label) ->
                    Chip(label, vm.theme == id) { vm.theme = id; vm.next() }
                }
            }
            Spacer(Modifier.height(10.dp))
            val bannerColor by animateColorAsState(when (vm.state) {
                PuzzleState.WRONG -> Color(0xFF7A1F1F); PuzzleState.SOLVED -> Color(0xFF1F6B3A)
                PuzzleState.CORRECT_STEP -> Color(0xFF2B5C2F); PuzzleState.FAILED_SOLVED -> Color(0xFF5C4A1F); else -> Color(0x33FFFFFF)
            }, label = "banner")
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(bannerColor).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                PieceIcon(if (vm.solverColor == PieceColor.WHITE) "wK" else "bK", 30.dp)
                Spacer(Modifier.width(10.dp))
                AnimatedContent(vm.message, transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.9f)) togetherWith fadeOut() }, label = "msg") {
                    Text(it, color = VColors.Text, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.weight(1f))
                vm.puzzle?.let { Text("★ ${it.rating}", color = VColors.Gold, fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.height(8.dp))
            vm.version
            if (vm.state == PuzzleState.EMPTY) {
                Text("No puzzles for this theme yet. Import a Lichess puzzle CSV or pick another theme.", color = VColors.TextDim)
            } else ChessBoard(
                pieces = vm.model.pieces(), flipped = vm.solverColor == PieceColor.BLACK,
                boardTheme = BoardThemes.of(settings.boardTheme), pieceTheme = PieceThemes.of(settings.pieceTheme),
                selected = vm.selected, legalTargets = if (settings.showLegal) vm.targets else emptyList(),
                lastMove = vm.model.lastPly?.let { sqIndex(it.move.from) to sqIndex(it.move.to) },
                checkSquare = if (vm.model.lastPly?.isCheck == true) vm.model.kingIndex(vm.model.sideToMove) else null,
                marks = vm.marks, showCoords = settings.showCoords, draggable = vm.solverColor, burst = vm.burst, shakeKey = vm.shakeKey,
                onSquareTap = vm::tap, onDragStart = vm::dragStart, onDrop = vm::drop,
            )
            Spacer(Modifier.height(12.dp))
            val done = vm.state == PuzzleState.SOLVED || vm.state == PuzzleState.FAILED_SOLVED
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!done) {
                    GlowButton("💡 Hint", Modifier.weight(1f), brush = androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0x44FFFFFF), Color(0x22FFFFFF))),
                        textColor = VColors.Text) { vm.hint() }
                    GlowButton("Solution", Modifier.weight(1f), brush = androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0x44FFFFFF), Color(0x22FFFFFF))),
                        textColor = VColors.Text) { vm.showSolution() }
                }
                GlowButton(if (done) "Next Puzzle →" else "Skip", Modifier.weight(1f)) { vm.next() }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlowButton("📅 Daily (Lichess)", Modifier.weight(1f), brush = VColors.tealBrush) { vm.loadDaily() }
                GlowButton("🌐 New online", Modifier.weight(1f), brush = VColors.violetBrush, textColor = Color.White) { vm.loadOnline() }
            }
            importMsg?.let { Text(it, color = VColors.Teal, modifier = Modifier.padding(top = 8.dp)) }
            vm.puzzle?.let { p ->
                Spacer(Modifier.height(10.dp))
                Text("Puzzle ${p.id} • ${p.themeList.take(4).joinToString(" · ") { PUZZLE_THEMES[it] ?: it }}", color = VColors.TextDim, fontSize = 11.sp)
            }
            Text("${PuzzleRepository.totalCount} puzzles available (${PuzzleRepository.importedCount} imported). Puzzles from the Lichess database (CC0).",
                color = VColors.TextDim, fontSize = 11.sp)
            BottomSpacer()
        }
        Confetti(if (vm.solvedKey > 0) vm.solvedKey else null)

        vm.promotionPending?.let {
            Box(Modifier.fillMaxSize().background(Color(0xAA000000)).clickable { vm.promote(null) }, contentAlignment = Alignment.Center) {
                GlassCard {
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(PieceType.QUEEN to "Q", PieceType.ROOK to "R", PieceType.BISHOP to "B", PieceType.KNIGHT to "N").forEach { (t, s) ->
                            Box(Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).border(1.dp, VColors.Gold, RoundedCornerShape(14.dp))
                                .clickable { vm.promote(t) }, contentAlignment = Alignment.Center) {
                                PieceIcon((if (vm.solverColor == PieceColor.WHITE) "w" else "b") + s, 54.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatPill(label: String, value: String, color: Color, modifier: Modifier, delta: Int? = null) {
    GlassCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(value, color = color, fontWeight = FontWeight.Black, fontSize = 20.sp)
                delta?.let { Text(if (it >= 0) " +$it" else " $it", color = if (it >= 0) VColors.Good else VColors.Bad, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
            }
            Text(label, color = VColors.TextDim, fontSize = 11.sp, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
