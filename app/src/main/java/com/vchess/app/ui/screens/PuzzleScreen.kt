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
import com.vchess.app.data.Daily
import com.vchess.app.data.Prefs
import com.vchess.app.puzzles.RUSH_STRIKES
import com.vchess.app.puzzles.Rush
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
fun PuzzleScreen(vm: PuzzleViewModel, onBack: (() -> Unit)? = null) {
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
            val rush = vm.rush
            if (rush != null) {
                RushHud(rush)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatPill("Rating", stats.puzzleRating.toString(), VColors.Gold, Modifier.weight(1f), vm.ratingDelta)
                    StatPill("Streak", "🔥 ${stats.puzzleStreak}", VColors.Amber, Modifier.weight(1f))
                    StatPill("Day streak", "📅 ${Daily.currentStreak}", VColors.Teal, Modifier.weight(1f))
                }
                Spacer(Modifier.height(10.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(PUZZLE_THEMES.entries.toList()) { (id, label) ->
                        Chip(label, vm.theme == id) { vm.theme = id; vm.next() }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            val bannerColor by animateColorAsState(when (vm.state) {
                PuzzleState.WRONG -> VColors.Bad.copy(alpha = 0.22f); PuzzleState.SOLVED -> VColors.Good.copy(alpha = 0.22f)
                PuzzleState.CORRECT_STEP -> VColors.Good.copy(alpha = 0.14f); PuzzleState.FAILED_SOLVED -> VColors.palette.warn.copy(alpha = 0.2f); else -> VColors.SurfaceHi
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
            if (rush != null) {
                if (rush.over) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlowButton("Back to puzzles", Modifier.weight(1f), brush = VColors.neutralBrush) { vm.exitRush() }
                        GlowButton("Play again", Modifier.weight(1f), brush = VColors.emberBrush, textColor = Color.White) { vm.startRush() }
                    }
                } else GlowButton("End rush", Modifier.fillMaxWidth(), brush = VColors.neutralBrush) { vm.endRush() }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!done) {
                        GlowButton("Hint", Modifier.weight(1f), brush = VColors.neutralBrush) { vm.hint() }
                        GlowButton("Solution", Modifier.weight(1f), brush = VColors.neutralBrush) { vm.showSolution() }
                    }
                    GlowButton(if (done) "Next Puzzle →" else "Skip", Modifier.weight(1f)) { vm.next() }
                }
                Spacer(Modifier.height(10.dp))
                GlowButton("⚡ Puzzle Rush · 3 min", Modifier.fillMaxWidth(), brush = VColors.emberBrush, textColor = Color.White) { vm.startRush() }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlowButton("Daily puzzle", Modifier.weight(1f), brush = VColors.tealBrush) { vm.loadDaily() }
                    GlowButton("New from Lichess", Modifier.weight(1f), brush = VColors.violetBrush, textColor = Color.White) { vm.loadOnline() }
                }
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
private fun RushHud(rush: Rush) {
    val secs = ((rush.remainingMs + 999) / 1000).toInt()
    val low = !rush.over && secs <= 20
    GlassCard {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("⚡ Puzzle Rush", color = VColors.Text, fontWeight = FontWeight.Black, fontSize = 18.sp)
                Spacer(Modifier.weight(1f))
                Text("%d:%02d".format(secs / 60, secs % 60), color = if (low) VColors.Bad else VColors.Text,
                    fontWeight = FontWeight.Black, fontSize = 22.sp,
                    modifier = Modifier.semantics { contentDescription = "$secs seconds left" })
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Score ${rush.score}", color = VColors.Gold, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.width(12.dp))
                Text((0 until RUSH_STRIKES).joinToString(" ") { if (it < RUSH_STRIKES - rush.strikes) "❤️" else "🖤" }, fontSize = 14.sp,
                    modifier = Modifier.semantics { contentDescription = "${RUSH_STRIKES - rush.strikes} lives left" })
                Spacer(Modifier.weight(1f))
                Text("Best ${Daily.rushBest}", color = VColors.TextDim, fontSize = 13.sp)
            }
            if (rush.over) {
                Spacer(Modifier.height(6.dp))
                Text(if (rush.newBest) "New personal best! 🎉" else "Puzzles get harder as your score rises. Try again to beat ${Daily.rushBest}.",
                    color = if (rush.newBest) VColors.Good else VColors.TextDim, fontSize = 13.sp)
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
