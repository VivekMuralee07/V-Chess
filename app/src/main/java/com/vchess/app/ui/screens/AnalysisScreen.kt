package com.vchess.app.ui.screens

import kotlinx.coroutines.launch

import androidx.compose.runtime.rememberCoroutineScope

import androidx.compose.runtime.mutableStateOf

import androidx.compose.runtime.remember

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.automirrored.filled.LastPage
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.analysis.AnalysisViewModel
import com.vchess.app.analysis.MoveClass
import com.vchess.app.chess.ChessModel
import com.vchess.app.chess.sqFromName
import com.vchess.app.chess.sqIndex
import com.vchess.app.data.Prefs
import com.vchess.app.ui.board.BoardArrow
import com.vchess.app.ui.board.BoardThemes
import com.vchess.app.ui.board.ChessBoard
import com.vchess.app.ui.board.PieceThemes
import com.vchess.app.ui.board.SquareMark
import com.vchess.app.ui.components.EvalBar
import com.vchess.app.ui.components.EvalGraph
import com.vchess.app.ui.components.GlassCard
import com.vchess.app.ui.components.GlowButton
import com.vchess.app.ui.theme.VColors
import io.github.alluhemanth.chess.core.piece.PieceColor

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalysisScreen(vm: AnalysisViewModel, gameId: Long, onBack: () -> Unit) {
    LaunchedEffect(gameId) { vm.load(gameId) }
    val settings by Prefs.settings.collectAsState()
    val g = vm.game
    val review = vm.review
    val context = LocalContext.current
    var shareMenu by remember { mutableStateOf(false) }
    var gifProgress by remember { mutableStateOf<Float?>(null) }
    val scope = rememberCoroutineScope()
    var reviewTab by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    ScreenScaffold("Game Review", onBack, actions = {
        IconButton(onClick = { vm.flipped = !vm.flipped }) { Icon(Icons.Filled.SwapVert, "Flip", tint = VColors.Text) }
        Box {
            IconButton(onClick = { shareMenu = true }) { Icon(Icons.Filled.Share, "Share", tint = VColors.Text) }
            androidx.compose.material3.DropdownMenu(shareMenu, { shareMenu = false }) {
                androidx.compose.material3.DropdownMenuItem({ Text("Share PGN") }, onClick = {
                    shareMenu = false; com.vchess.app.share.Share.text(context, g?.pgn ?: "", "Share PGN")
                })
                androidx.compose.material3.DropdownMenuItem({ Text("Share position as image") }, onClick = {
                    shareMenu = false
                    val ply = vm.model.plies.getOrNull(vm.current)
                    val fen = ply?.fenAfter ?: vm.model.startFen
                    val last = ply?.let { com.vchess.app.chess.sqIndex(it.move.from) to com.vchess.app.chess.sqIndex(it.move.to) }
                    scope.launch {
                        val f = com.vchess.app.share.Share.positionPng(context, fen, vm.flipped, last,
                            g?.let { "${it.white} vs ${it.black}" + (ply?.let { p -> " · move ${(vm.current + 2) / 2}" } ?: "") })
                        com.vchess.app.share.Share.send(context, f, "image/png", "Share position")
                    }
                })
                androidx.compose.material3.DropdownMenuItem({ Text("Share game as GIF") }, enabled = gifProgress == null, onClick = {
                    shareMenu = false
                    val game = g ?: return@DropdownMenuItem
                    gifProgress = 0f
                    scope.launch {
                        runCatching {
                            com.vchess.app.share.Share.gameGif(context, game.startFen, game.moves, vm.flipped,
                                "${game.white} vs ${game.black} · ${game.result}") { p -> gifProgress = p }
                        }.onSuccess { com.vchess.app.share.Share.send(context, it, "image/gif", "Share game") }
                        gifProgress = null
                    }
                })
            }
        }
    }) {
        if (g == null) { Text("Game not found", color = VColors.TextDim); return@ScreenScaffold }
        gifProgress?.let { p ->
            Text("Creating GIF… ${(p * 100).toInt()}%", color = VColors.Teal, fontSize = 12.sp)
            androidx.compose.material3.LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth().padding(vertical = 4.dp), color = VColors.Teal)
        }
        Text("${g.white}  vs  ${g.black}", color = VColors.Text, fontWeight = FontWeight.Bold)
        Text("${g.result} • ${g.reason} • ${g.timeControl}", color = VColors.TextDim, fontSize = 12.sp)
        com.vchess.app.chess.OpeningBook.forGame(vm.model.startFen, vm.model.plies.take(40).map { it.fenAfter })?.let {
            Text("📖 ${it.display}", color = VColors.Teal, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))

        val cur = vm.current
        val ply = vm.model.plies.getOrNull(cur)
        val fen = ply?.fenAfter ?: vm.model.startFen
        val pieces = ChessModel(fen).pieces()
        val mr = review?.moves?.getOrNull(cur)
        val nextReview = review?.moves?.getOrNull(cur + 1)
        val arrows = buildList {
            // Engine's best reply in the current position
            nextReview?.bestMoveUci?.let { add(BoardArrow(sqFromName(it.substring(0, 2)), sqFromName(it.substring(2, 4)), Color(0xBB7FB13C))) }
            // What should have been played instead of a bad move
            if (mr != null && mr.classification.ordinal >= MoveClass.INACCURACY.ordinal) mr.bestMoveUci?.let {
                add(BoardArrow(sqFromName(it.substring(0, 2)), sqFromName(it.substring(2, 4)), Color(0xBB4FC3F7)))
            }
        }
        val marks = mr?.let { listOf(SquareMark(sqIndex(it.ply.move.to), Color(mr.classification.color).copy(alpha = 0.45f))) } ?: emptyList()

        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            EvalBar(review?.evals?.getOrNull(cur + 1), vm.flipped, Modifier.padding(end = 6.dp))
            Box(Modifier.weight(1f)) {
                ChessBoard(pieces, flipped = vm.flipped, boardTheme = BoardThemes.of(settings.boardTheme), pieceTheme = PieceThemes.of(settings.pieceTheme),
                    lastMove = ply?.let { sqIndex(it.move.from) to sqIndex(it.move.to) }, arrows = arrows, marks = marks,
                    checkSquare = if (ply?.isCheck == true) ChessModel(fen).let { it.kingIndex(it.sideToMove) } else null,
                    showCoords = settings.showCoords, onSquareTap = { vm.goTo(cur + 1) })
                if (mr != null) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(34.dp).clip(CircleShape)
                    .background(Color(mr.classification.color)), contentAlignment = Alignment.Center) {
                    Text(mr.classification.symbol, color = Color.White, fontWeight = FontWeight.Black, fontSize = 14.sp)
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            IconButton(onClick = { vm.goTo(-1) }) { Icon(Icons.Filled.FirstPage, "Start", tint = VColors.Text) }
            IconButton(onClick = { vm.goTo(cur - 1) }) { Icon(Icons.Filled.ChevronLeft, "Previous", tint = VColors.Text) }
            IconButton(onClick = { vm.goTo(cur + 1) }) { Icon(Icons.Filled.ChevronRight, "Next", tint = VColors.Text) }
            IconButton(onClick = { vm.goTo(vm.model.plies.size - 1) }) { Icon(Icons.AutoMirrored.Filled.LastPage, "End", tint = VColors.Text) }
        }

        if (review == null) {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Analyzing with ${if (com.vchess.app.engine.StockfishBridge.available && com.vchess.app.engine.EngineNets.isReady) "Stockfish 17.1" else "V-Chess Lite"}…", color = VColors.Text)
                    Spacer(Modifier.height(8.dp))
                    val p by animateFloatAsState(vm.progress, tween(300), label = "p")
                    LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), color = VColors.Gold)
                    Text("${(vm.progress * 100).toInt()}%", color = VColors.TextDim, fontSize = 12.sp)
                }
            }
            return@ScreenScaffold
        }

        // Current move explanation
        if (mr != null) GlassCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(Color(mr.classification.color)), contentAlignment = Alignment.Center) {
                    Text(mr.classification.symbol, color = Color.White, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("${mr.ply.san} is ${article(mr.classification.label)} ${mr.classification.label.lowercase()} move",
                        color = VColors.Text, fontWeight = FontWeight.Bold)
                    val best = mr.bestMoveSan
                    Text(when {
                        mr.classification.ordinal >= MoveClass.INACCURACY.ordinal && best != null -> "Best was $best. Eval ${mr.evalBefore.display} → ${mr.evalAfter.display}"
                        else -> "Eval ${mr.evalAfter.display}"
                    }, color = VColors.TextDim, fontSize = 13.sp)
                }
            }
        }

        // ---- tabs: Overview / Moves / Coach (board and navigation stay above) ----
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(VColors.SurfaceHi).padding(3.dp)) {
            listOf("Overview", "Moves", "Coach").forEachIndexed { i, t ->
                val sel = i == reviewTab
                Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (sel) VColors.Surface else Color.Transparent)
                    .clickable { reviewTab = i }.padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                    Text(t, color = if (sel) VColors.Text else VColors.TextDim, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
        when (reviewTab) {
        0 -> {
        SectionTitle("Evaluation")
        val marksG = review.moves.filter { it.classification in setOf(MoveClass.BLUNDER, MoveClass.MISTAKE, MoveClass.BRILLIANT, MoveClass.MISSED_WIN) }
            .associate { it.index + 1 to Color(it.classification.color) }
        EvalGraph(review.evals, cur + 1, marks = marksG) { vm.goTo(it - 1) }

        SectionTitle("Accuracy")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AccuracyCard(g.white, review.white.accuracy, review.white.estimatedElo, true, Modifier.weight(1f))
            AccuracyCard(g.black, review.black.accuracy, review.black.estimatedElo, false, Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                listOf(MoveClass.BRILLIANT, MoveClass.GREAT, MoveClass.BEST, MoveClass.EXCELLENT, MoveClass.GOOD, MoveClass.BOOK,
                    MoveClass.INACCURACY, MoveClass.MISTAKE, MoveClass.MISSED_WIN, MoveClass.BLUNDER).forEach { c ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${review.white.counts[c] ?: 0}", color = VColors.Text, modifier = Modifier.width(36.dp), fontWeight = FontWeight.Bold)
                        Box(Modifier.size(22.dp).clip(CircleShape).background(Color(c.color)), contentAlignment = Alignment.Center) {
                            Text(c.symbol, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Black)
                        }
                        Text(c.label, color = Color(c.color), modifier = Modifier.weight(1f).padding(start = 10.dp))
                        Text("${review.black.counts[c] ?: 0}", color = VColors.Text, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        }
        1 -> {
        Spacer(Modifier.height(12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            review.moves.forEach { m ->
                val sel = m.index == cur
                Row(Modifier.clip(RoundedCornerShape(8.dp)).background(if (sel) VColors.AccentSoft else VColors.SurfaceHi)
                    .clickable { vm.goTo(m.index) }.padding(horizontal = 7.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (m.ply.moved.color == PieceColor.WHITE) Text("${m.index / 2 + 1}. ", color = if (sel) VColors.Accent else VColors.TextDim, fontSize = 12.sp)
                    Text(m.ply.san, color = if (sel) VColors.Accent else VColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    if (m.classification.ordinal >= MoveClass.INACCURACY.ordinal || m.classification == MoveClass.BRILLIANT || m.classification == MoveClass.GREAT)
                        Box(Modifier.padding(start = 4.dp).size(16.dp).clip(CircleShape).background(Color(m.classification.color)), contentAlignment = Alignment.Center) {
                            Text(m.classification.symbol, color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Black)
                        }
                }
            }
        }
        }
        else -> {
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth(), glow = VColors.violetBrush) {
            Column(Modifier.padding(16.dp)) {
                when {
                    vm.coachLoading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = VColors.Violet, strokeWidth = 3.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(if (settings.claudeApiKey.isNotBlank()) "Claude is studying your game…" else "Preparing your review…", color = VColors.Text)
                    }
                    vm.coachText != null -> AnimatedVisibility(true, enter = fadeIn() + expandVertically()) { CoachText(vm.coachText!!) }
                    else -> {
                        Text("Get a personalised, plain-English breakdown of your game: key moments, mistakes, and what to practise.",
                            color = VColors.TextDim, fontSize = 13.sp)
                        Spacer(Modifier.height(12.dp))
                        GlowButton("Get AI review", Modifier.fillMaxWidth(), brush = VColors.violetBrush, textColor = Color.White) { vm.askCoach() }
                        if (settings.claudeApiKey.isBlank()) Text("Using the offline coach. Add a Claude API key in Settings for deeper insights.",
                            color = VColors.TextDim, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }

        }
        }
        BottomSpacer()
    }
}

private fun article(word: String) = if (word.first().lowercaseChar() in "aeiou") "an" else "a"

@Composable
private fun AccuracyCard(name: String, acc: Double, elo: Int, white: Boolean, modifier: Modifier) {
    val a by animateFloatAsState(acc.toFloat(), tween(1400), label = "acc")
    GlassCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(14.dp).clip(CircleShape).background(if (white) Color.White else Color.Black))
            Text(name, color = VColors.TextDim, fontSize = 12.sp, maxLines = 1)
            Text("%.1f".format(a), color = VColors.Gold, fontSize = 32.sp, fontWeight = FontWeight.Black)
            Text("accuracy • ~$elo perf", color = VColors.TextDim, fontSize = 11.sp)
        }
    }
}

@Composable
internal fun CoachText(text: String) {
    Column {
        text.lines().forEach { raw ->
            val line = raw.trim()
            when {
                line.startsWith("## ") -> Text(line.removePrefix("## "), color = VColors.Gold, fontWeight = FontWeight.Bold,
                    fontSize = 16.sp, modifier = Modifier.padding(top = 10.dp, bottom = 4.dp))
                line.startsWith("- ") || line.startsWith("• ") -> Row(Modifier.padding(vertical = 2.dp)) {
                    Text("◆ ", color = VColors.Violet, fontSize = 12.sp)
                    Text(line.drop(2).replace("**", ""), color = VColors.Text, fontSize = 14.sp)
                }
                line.isBlank() -> Spacer(Modifier.height(4.dp))
                else -> Text(line.replace("**", ""), color = VColors.Text, fontSize = 14.sp)
            }
        }
    }
}
