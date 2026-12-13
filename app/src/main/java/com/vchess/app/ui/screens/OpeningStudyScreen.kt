package com.vchess.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.automirrored.filled.LastPage
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.analysis.evalVerdict
import com.vchess.app.chess.sqFromName
import com.vchess.app.chess.sqIndex
import com.vchess.app.data.Prefs
import com.vchess.app.engine.Eval
import com.vchess.app.openings.OpeningStudyViewModel
import com.vchess.app.openings.StudyMode
import com.vchess.app.ui.board.BoardArrow
import com.vchess.app.ui.board.BoardThemes
import com.vchess.app.ui.board.ChessBoard
import com.vchess.app.ui.board.PieceThemes
import com.vchess.app.ui.board.SquareMark
import com.vchess.app.ui.components.EvalBar
import com.vchess.app.ui.components.EvalGraph
import com.vchess.app.ui.components.GlowButton
import com.vchess.app.ui.components.screenBackground
import com.vchess.app.ui.theme.VColors
import io.github.alluhemanth.chess.core.piece.PieceColor

/** Interactive opening study: book line with notes, free exploration, practice mode, Stockfish and AI review. */
@Composable
fun OpeningStudyScreen(vm: OpeningStudyViewModel, key: String, onBack: () -> Unit, open: (String) -> Unit,
                       practice: Boolean = false, playFrom: (fen: String, color: String) -> Unit = { _, _ -> }) {
    LaunchedEffect(key) { if (practice) vm.startReview(key) else vm.load(key) }
    val line = vm.line
    Column(Modifier.fillMaxSize().screenBackground().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = VColors.Text) }
            Column(Modifier.weight(1f)) {
                Text(line?.title ?: "Loading…", color = VColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(line?.eco, line?.guide?.let { "for ${it.side}" }, line?.let { "${it.uci.size} plies" }).joinToString(" · "),
                    color = VColors.TextDim, fontSize = 12.sp)
            }
            if (line != null && !vm.isPosition) IconButton(onClick = vm::toggleRepertoire) {
                Icon(if (vm.inRepertoire) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                    if (vm.inRepertoire) "Remove from my repertoire" else "Add to my repertoire", tint = if (vm.inRepertoire) VColors.Accent else VColors.TextDim)
            }
            IconButton(onClick = {
                val side = if (vm.mode == StudyMode.PRACTICE) vm.practiceSide else if (vm.flipped) PieceColor.BLACK else PieceColor.WHITE
                playFrom(vm.fen, if (side == PieceColor.BLACK) "black" else "white")
            }) { Icon(Icons.Filled.SmartToy, "Play this position vs computer", tint = VColors.TextDim) }
            IconButton(onClick = { vm.flipped = !vm.flipped }) { Icon(Icons.Filled.SwapVert, "Flip board", tint = VColors.TextDim) }
        }
        if (line == null) return@Column
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth > maxHeight * 1.05f || maxWidth >= 720.dp
            val boxH = maxHeight
            if (wide) Row(Modifier.fillMaxSize().padding(8.dp)) {
                Column(Modifier.fillMaxHeight().widthIn(max = boxH)) {
                    BoardArea(vm, Modifier.weight(1f, fill = false))
                    Controls(vm)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    ModeSwitch(vm); Spacer(Modifier.height(6.dp)); CoachCard(vm, open)
                    Spacer(Modifier.height(6.dp)); StudyPanel(vm, open, Modifier.weight(1f))
                }
            } else Column(Modifier.fillMaxSize()) {
                BoardArea(vm, Modifier.padding(horizontal = 8.dp))
                Controls(vm)
                Column(Modifier.padding(horizontal = 10.dp)) { ModeSwitch(vm); Spacer(Modifier.height(6.dp)); CoachCard(vm, open) }
                Spacer(Modifier.height(6.dp))
                StudyPanel(vm, open, Modifier.weight(1f).padding(horizontal = 10.dp))
            }
        }
    }
}

@Composable
private fun BoardArea(vm: OpeningStudyViewModel, modifier: Modifier = Modifier) {
    val settings by Prefs.settings.collectAsState()
    val v = vm.version
    val model = vm.model
    val last = remember(v) { model.lastPly?.let { sqIndex(it.move.from) to sqIndex(it.move.to) } }
    val arrows = buildList {
        if (vm.mode == StudyMode.STUDY) {
            vm.nextBookMove?.let { u -> add(BoardArrow(sqFromName(u.substring(0, 2)), sqFromName(u.substring(2, 4)), Color(0xCC4C8DFF))) }
            vm.live.firstOrNull()?.pv?.firstOrNull()?.takeIf { vm.liveFen == model.fen && it != vm.nextBookMove }
                ?.let { u -> add(BoardArrow(sqFromName(u.substring(0, 2)), sqFromName(u.substring(2, 4)), Color(0xAA2FBF71))) }
        }
    }
    val marks = listOfNotNull(vm.hintSquare?.let { SquareMark(it, Color(0x994C8DFF)) })
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BoxWithConstraints(Modifier.weight(1f)) {
            val size = minOf(maxWidth - 20.dp, maxHeight)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                EvalBar(vm.currentEval, vm.flipped, Modifier.height(size), width = 14.dp, showLabel = false)
                Spacer(Modifier.width(6.dp))
                Box(Modifier.size(size)) {
                    v
                    ChessBoard(model.pieces(), boardTheme = BoardThemes.of(settings.boardTheme), pieceTheme = PieceThemes.of(settings.pieceTheme),
                        flipped = vm.flipped, selected = vm.selected, legalTargets = vm.targets, lastMove = last,
                        checkSquare = if (model.isInCheck()) model.kingIndex(model.sideToMove) else null,
                        arrows = arrows, marks = marks, draggable = if (vm.canMove) model.sideToMove else null,
                        onSquareTap = vm::onSquareTap, onDragStart = vm::onDragStart, onDrop = vm::onDrop)
                }
            }
        }
    }
}

@Composable
private fun Controls(vm: OpeningStudyViewModel) {
    val v = vm.version
    if (vm.mode == StudyMode.PRACTICE) { Spacer(Modifier.height(8.dp)); return }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
        v
        val study = vm.mode == StudyMode.STUDY
        IconButton(onClick = vm::toStart, enabled = study && vm.played.isNotEmpty()) { Icon(Icons.Filled.FirstPage, "Start", tint = VColors.Text) }
        IconButton(onClick = { vm.back() }, enabled = study && vm.played.isNotEmpty()) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous move", tint = VColors.Text) }
        IconButton(onClick = vm::toggleAutoplay, enabled = study) { Icon(if (vm.autoplay) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (vm.autoplay) "Pause" else "Play through", tint = VColors.Accent) }
        IconButton(onClick = { vm.forward() }, enabled = study && !vm.atEnd) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next move", tint = VColors.Text) }
        IconButton(onClick = vm::toEnd, enabled = study && !vm.atEnd) { Icon(Icons.AutoMirrored.Filled.LastPage, "End", tint = VColors.Text) }
    }
}

@Composable
private fun ModeSwitch(vm: OpeningStudyViewModel) {
    if (vm.isPosition) return
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(VColors.Surface).border(1.dp, VColors.Outline, RoundedCornerShape(12.dp)).padding(3.dp)) {
        listOf(StudyMode.STUDY to "Study", StudyMode.PRACTICE to "Practice").forEach { (m, label) ->
            val sel = vm.mode == m
            Box(Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).background(if (sel) VColors.AccentSoft else Color.Transparent)
                .clickable { vm.switchMode(m) }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                Text(label, color = if (sel) VColors.Accent else VColors.TextDim, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal, fontSize = 14.sp)
            }
        }
    }
}

/** The explanation of the move just played (study) or practice feedback. */
@Composable
private fun CoachCard(vm: OpeningStudyViewModel, open: (String) -> Unit) {
    val v = vm.version
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(VColors.Surface).border(1.dp, VColors.Outline, shape).padding(12.dp)) {
        v
        if (vm.mode == StudyMode.PRACTICE) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Play as", color = VColors.TextDim, fontSize = 13.sp)
                Spacer(Modifier.width(8.dp))
                listOf(PieceColor.WHITE to "White", PieceColor.BLACK to "Black").forEach { (c, l) ->
                    val sel = vm.practiceSide == c
                    Text(l, color = if (sel) VColors.Accent else VColors.Text, fontSize = 13.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(end = 6.dp).clip(RoundedCornerShape(50)).background(if (sel) VColors.AccentSoft else VColors.SurfaceHi)
                            .clickable { vm.startPractice(c) }.padding(horizontal = 12.dp, vertical = 5.dp))
                }
                Spacer(Modifier.weight(1f))
                Text("${minOf(vm.played.size, vm.book.size)}/${vm.book.size}", color = VColors.TextDim, fontSize = 12.sp)
            }
            Spacer(Modifier.height(8.dp))
            val fb = vm.feedback
            if (fb != null) {
                Text(fb.title, color = if (fb.good) VColors.Good else VColors.Bad, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                if (fb.text.isNotBlank()) Text(fb.text, color = VColors.Text, fontSize = 13.sp, lineHeight = 18.sp)
            } else Text(if (vm.model.sideToMove == vm.practiceSide) "Your move: play the book move for ${if (vm.practiceSide == PieceColor.WHITE) "White" else "Black"}." else "Waiting for the opponent's book move…",
                color = VColors.Text, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (vm.completed) GlowButton("Practise again", Modifier.weight(1f)) { vm.startPractice(vm.practiceSide) }
                else {
                    GlowButton("Hint", Modifier.weight(1f), brush = VColors.neutralBrush, textColor = VColors.Text) { vm.hint() }
                    GlowButton("Show move", Modifier.weight(1f), brush = VColors.neutralBrush, textColor = VColors.Text) { vm.showAnswer() }
                }
            }
            if (vm.mistakes > 0) Text("Mistakes: ${vm.mistakes}", color = VColors.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            return@Column
        }
        // Study mode
        val ply = vm.played.size
        val sans = remember(v) { vm.sanList() }
        if (ply == 0) {
            Text("Starting position", color = VColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text(vm.line?.guide?.summary ?: vm.line?.trapText ?: "Tap ▶ or the arrow to step through the line. You can also play any move on the board to explore with Stockfish.",
                color = VColors.TextDim, fontSize = 13.sp, lineHeight = 18.sp)
        } else {
            val n = (ply - 1) / 2 + 1
            val label = if ((ply - 1) % 2 == 0) "$n. ${sans.last()}" else "$n... ${sans.last()}"
            val note = if (vm.onBook) vm.line?.notes?.getOrNull(ply - 1) else null
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, color = VColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                Spacer(Modifier.width(8.dp))
                Tag(if (vm.onBook) "Book" else "Off book")
                Spacer(Modifier.weight(1f))
                vm.currentEval?.let { Text(it.display, color = VColors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
            }
            Spacer(Modifier.height(4.dp))
            when {
                note != null -> Text(note, color = VColors.Text, fontSize = 13.sp, lineHeight = 18.sp)
                vm.onBook -> Text(vm.positionName?.let { "Book move. Position: $it." } ?: "Book move.", color = VColors.Text, fontSize = 13.sp)
                else -> Column {
                    Text("You left the book line. Stockfish: ${evalVerdict(vm.currentEval).lowercase()}." + (vm.positionName?.let { " Known as $it." } ?: ""),
                        color = VColors.Text, fontSize = 13.sp, lineHeight = 18.sp)
                    Text("Back to the book line", color = VColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp).clickable { vm.backToBook() })
                }
            }
            if (vm.onBook && vm.atEnd && ply >= vm.book.size && vm.line?.trapText != null)
                Text(vm.line?.trapText ?: "", color = VColors.Amber, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
        }
        if (vm.mainKey != null && vm.line?.key != vm.mainKey)
            Text("Back to the main line", color = VColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 6.dp).clickable { vm.backToMain() })
    }
}

@Composable
private fun StudyPanel(vm: OpeningStudyViewModel, open: (String) -> Unit, modifier: Modifier) {
    val hasGuide = vm.line?.guide != null
    val tabs = listOf("Moves", "Engine", "AI review") + (if (hasGuide) listOf("Guide") else emptyList())
    var tab by rememberSaveable { mutableIntStateOf(0) }
    if (tab >= tabs.size) tab = 0
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(VColors.Surface).border(1.dp, VColors.Outline, RoundedCornerShape(14.dp))) {
        Row(Modifier.fillMaxWidth().padding(4.dp)) {
            tabs.forEachIndexed { i, t ->
                val sel = i == tab
                Box(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (sel) VColors.SurfaceHi else Color.Transparent)
                    .clickable { tab = i }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Text(t, color = if (sel) VColors.Text else VColors.TextDim, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal, fontSize = 13.sp, maxLines = 1)
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp)) {
            when (tabs[tab]) {
                "Moves" -> MovesList(vm)
                "Engine" -> EnginePanel(vm)
                "AI review" -> AiPanel(vm)
                else -> GuidePanel(vm, open)
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MovesList(vm: OpeningStudyViewModel) {
    val v = vm.version
    val book = remember(vm.line) { vm.bookSans() }
    val played = remember(v) { vm.sanList() }
    val onBook = vm.bookPly
    val evals = vm.lineEvals
    Text("Book line", color = VColors.TextDim, fontSize = 12.sp)
    Spacer(Modifier.height(6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        book.forEachIndexed { i, san ->
            val current = vm.onBook && i == vm.played.size - 1
            val reached = i < onBook
            val hidden = vm.mode == StudyMode.PRACTICE && !reached
            val label = (if (i % 2 == 0) "${i / 2 + 1}. " else "") + if (hidden) "?" else san
            val e = if (hidden) null else evals.getOrNull(i + 1)
            Column(Modifier.clip(RoundedCornerShape(8.dp)).background(if (current) VColors.AccentSoft else if (reached) VColors.SurfaceHi else Color.Transparent)
                .clickable(enabled = vm.mode == StudyMode.STUDY) { vm.backToBook(); vm.jump(i + 1) }.padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(label, color = if (current) VColors.Accent else VColors.Text, fontWeight = if (current) FontWeight.Bold else FontWeight.Medium, fontSize = 14.sp)
                Text(e?.display ?: "·", color = VColors.TextDim, fontSize = 10.sp)
            }
        }
    }
    if (played.size > onBook) {
        Spacer(Modifier.height(12.dp))
        Text("Your moves after leaving the book", color = VColors.TextDim, fontSize = 12.sp)
        Spacer(Modifier.height(4.dp))
        Text(played.drop(onBook).mapIndexed { j, s -> val i = onBook + j; if (i % 2 == 0) "${i / 2 + 1}. $s" else if (j == 0) "${i / 2 + 1}... $s" else s }.joinToString(" "),
            color = VColors.Amber, fontSize = 14.sp)
    }
    Spacer(Modifier.height(10.dp))
    Text("Evaluations come from Stockfish 17.1 for the position after each book move (White's view).", color = VColors.TextDim, fontSize = 11.sp)
}

@Composable
private fun EnginePanel(vm: OpeningStudyViewModel) {
    val v = vm.version
    val e = vm.currentEval
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(e?.display ?: "…", color = VColors.Text, fontWeight = FontWeight.Bold, fontSize = 26.sp)
        Spacer(Modifier.width(10.dp))
        Column {
            Text(evalVerdict(e), color = VColors.Text, fontWeight = FontWeight.SemiBold)
            Text(if (vm.liveDepth > 0) "Stockfish 17.1 · depth ${vm.liveDepth}" else "Stockfish is thinking…", color = VColors.TextDim, fontSize = 12.sp)
        }
    }
    Spacer(Modifier.height(10.dp))
    Text("Best moves here", color = VColors.TextDim, fontSize = 12.sp)
    v
    if (vm.live.isEmpty()) Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = VColors.Accent); Spacer(Modifier.width(8.dp))
        Text("Analysing…", color = VColors.TextDim, fontSize = 13.sp)
    }
    vm.live.forEach { l ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
            Text(l.eval.display, color = VColors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.width(52.dp)
                .clip(RoundedCornerShape(6.dp)).background(VColors.SurfaceHi).padding(horizontal = 6.dp, vertical = 2.dp))
            Spacer(Modifier.width(8.dp))
            Text(vm.pvToSan(vm.liveFen, l.pv), color = VColors.Text, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
    val evals = vm.lineEvals.toList()
    if (evals.count { it != null } >= 2) {
        Spacer(Modifier.height(12.dp))
        Text("Evaluation along the book line", color = VColors.TextDim, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        val filled = remember(evals) { var p = Eval(0); evals.map { (it ?: p).also { x -> p = x } } }
        EvalGraph(filled, if (vm.onBook) vm.played.size else -1, onSelect = { i -> if (vm.mode == StudyMode.STUDY) { vm.backToBook(); vm.jump(i) } })
        val final = evals.lastOrNull()
        if (final != null) Text("After the full line: ${final.display} (${evalVerdict(final).lowercase()}).", color = VColors.Text, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun AiPanel(vm: OpeningStudyViewModel) {
    val v = vm.version
    val settings by Prefs.settings.collectAsState()
    v
    val fresh = vm.aiForFen == vm.fen
    Text(if (settings.claudeApiKey.isBlank()) "Offline review from the guide and Stockfish. Add a Claude API key in Settings for an in-depth AI review."
        else "Claude explains this opening and the current position, using Stockfish's evaluation as ground truth.",
        color = VColors.TextDim, fontSize = 12.sp)
    Spacer(Modifier.height(8.dp))
    if (vm.aiLoading) Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = VColors.Accent); Spacer(Modifier.width(8.dp))
        Text("Reviewing the position…", color = VColors.Text)
    } else GlowButton(if (vm.aiText != null && !fresh) "Review this new position" else if (vm.aiText != null) "Reviewed" else "Review this position", Modifier.fillMaxWidth()) { vm.requestAiReview() }
    vm.aiText?.let {
        Spacer(Modifier.height(8.dp))
        if (!fresh) Text("Review of an earlier position:", color = VColors.TextDim, fontSize = 12.sp)
        CoachText(it)
    }
}

@Composable
private fun GuidePanel(vm: OpeningStudyViewModel, open: (String) -> Unit) {
    val g = vm.line?.guide ?: return
    @Composable fun H(t: String) = Text(t, color = VColors.Accent, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
    @Composable fun P(t: String) = Text(t, color = VColors.Text, fontSize = 14.sp, lineHeight = 20.sp)
    @Composable fun Bullets(items: List<String>) = items.forEach { Row(Modifier.padding(vertical = 2.dp)) { Text("•  ", color = VColors.Accent); P(it) } }
    if (vm.line?.key?.startsWith("c:") == true) Text("Related guide: ${g.name}", color = VColors.Accent, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clickable { open("g:${g.id}") }.padding(vertical = 4.dp))
    H("Overview"); P(g.summary)
    if (g.keyIdeas.isNotEmpty()) { H("Key ideas"); Bullets(g.keyIdeas) }
    if (g.history.isNotBlank()) { H("History"); P(g.history) }
    if (g.notes.isNotEmpty()) {
        H("Every move explained")
        val sans = g.sans
        sans.forEachIndexed { i, s ->
            val label = if (i % 2 == 0) "${i / 2 + 1}. $s" else "${i / 2 + 1}... $s"
            Row(Modifier.fillMaxWidth().clickable { if (vm.line?.key == "g:${g.id}") { vm.switchMode(StudyMode.STUDY); vm.backToBook(); vm.jump(i + 1) } }.padding(vertical = 4.dp)) {
                Text(label, color = VColors.Text, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.width(78.dp))
                Text(g.notes.getOrElse(i) { "" }, color = VColors.Text, fontSize = 13.sp, lineHeight = 18.sp)
            }
        }
    }
    if (g.whitePlans.isNotEmpty()) { H("Plans for White"); Bullets(g.whitePlans) }
    if (g.blackPlans.isNotEmpty()) { H("Plans for Black"); Bullets(g.blackPlans) }
    if (g.structure.isNotBlank()) { H("Pawn structure"); P(g.structure) }
    if (g.traps.isNotEmpty()) {
        H("Traps & sharp lines")
        g.traps.forEachIndexed { i, t ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp)).background(VColors.SurfaceHi)
                .clickable { vm.switchMode(StudyMode.STUDY); vm.load("t:${g.id}:$i") }.padding(10.dp)) {
                Text(t.name, color = VColors.Text, fontWeight = FontWeight.SemiBold)
                Text(t.text, color = VColors.TextDim, fontSize = 13.sp, lineHeight = 18.sp)
                Text("Play through on the board ›", color = VColors.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
    if (g.mistakes.isNotEmpty()) { H("Common mistakes"); Bullets(g.mistakes) }
    g.source?.let { Text("Opening description: $it", color = VColors.TextDim, fontSize = 11.sp, modifier = Modifier.padding(top = 12.dp)) }
}
