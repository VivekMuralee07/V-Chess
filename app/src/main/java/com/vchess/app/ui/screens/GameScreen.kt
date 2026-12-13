package com.vchess.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.chess.ChessModel
import com.vchess.app.chess.formatClock
import com.vchess.app.chess.sqFromName
import com.vchess.app.chess.symbol
import com.vchess.app.data.Prefs
import com.vchess.app.game.GameMode
import com.vchess.app.game.GameViewModel
import com.vchess.app.online.OnlineSession
import com.vchess.app.ui.board.BoardArrow
import com.vchess.app.ui.board.BoardThemes
import com.vchess.app.ui.board.ChessBoard
import com.vchess.app.ui.board.PieceThemes
import com.vchess.app.ui.board.SquareMark
import com.vchess.app.ui.components.BotAvatar
import com.vchess.app.ui.components.BotPersonas
import com.vchess.app.ui.components.Confetti
import com.vchess.app.ui.components.EvalBar
import com.vchess.app.ui.components.EvalGraph
import com.vchess.app.ui.components.GlassCard
import com.vchess.app.ui.components.GlowButton
import com.vchess.app.ui.components.InitialAvatar
import com.vchess.app.ui.components.PieceIcon
import com.vchess.app.ui.components.PlayerAvatar
import com.vchess.app.ui.components.PlayerStrip
import com.vchess.app.ui.components.ThinkingDots
import com.vchess.app.ui.components.screenBackground
import com.vchess.app.ui.theme.VColors
import io.github.alluhemanth.chess.core.piece.PieceColor
import io.github.alluhemanth.chess.core.piece.PieceType
import kotlinx.coroutines.delay

@Composable
fun GameScreen(vm: GameViewModel, onExit: () -> Unit, onReview: (Long) -> Unit) {
    var confirmResign by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var showChat by remember { mutableStateOf(false) }
    var resultDismissed by remember(vm.savedGameId, vm.outcome) { mutableStateOf(false) }
    var pendingAssist by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun exit() { if (vm.mode == GameMode.ONLINE) vm.leaveOnline() else vm.persist(); onExit() }
    fun requestLeave() { if (vm.outcome == null && vm.model.plies.isNotEmpty()) confirmLeave = true else exit() }
    BackHandler { requestLeave() }

    // Save when the app goes to the background; heal the online connection when it comes back.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            when (e) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> vm.persist()
                androidx.lifecycle.Lifecycle.Event.ON_START -> OnlineSession.ensureConnected()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    // 3D card-flip when the board orientation changes
    val flipRot = remember { Animatable(0f) }
    var shownFlipped by remember { mutableStateOf(vm.flipped) }
    LaunchedEffect(vm.flipped) {
        if (shownFlipped != vm.flipped) {
            flipRot.animateTo(90f, tween(200, easing = FastOutSlowInEasing))
            shownFlipped = vm.flipped
            flipRot.snapTo(-90f)
            flipRot.animateTo(0f, spring(0.7f, 400f))
        }
    }
    val onAssist: (() -> Unit) -> Unit = { action -> if (vm.assistanceCostsRating) pendingAssist = action else action() }

    Box(Modifier.fillMaxSize().screenBackground()) {
        BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            val wide = maxWidth > maxHeight * 1.05f || maxWidth >= 720.dp
            if (wide) {
                // Landscape / tablet: board on the left, panel on the right.
                val boardSide = minOf(maxWidth * 0.58f, maxHeight - 120.dp)
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.width(boardSide + 24.dp).fillMaxHeight().padding(horizontal = 8.dp), verticalArrangement = Arrangement.Center) {
                        BoardColumn(vm, shownFlipped, flipRot.value)
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().padding(end = 8.dp)) {
                        TopBar(vm, ::requestLeave)
                        if (vm.mode == GameMode.ONLINE && vm.outcome == null) ConnectionBanner(vm)
                        GamePanel(vm, Modifier.weight(1f))
                        ActionArea(vm, onResign = { confirmResign = true }, onChat = { showChat = true }, onAssist = onAssist)
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    TopBar(vm, ::requestLeave)
                    if (vm.mode == GameMode.ONLINE && vm.outcome == null) ConnectionBanner(vm)
                    BoardColumn(vm, shownFlipped, flipRot.value)
                    GamePanel(vm, Modifier.weight(1f))
                    ActionArea(vm, onResign = { confirmResign = true }, onChat = { showChat = true }, onAssist = onAssist)
                }
            }
        }

        PromotionPicker(vm)
        Toast(vm)

        if (vm.drawOffered && vm.outcome == null) AlertDialog(onDismissRequest = { vm.answerDraw(false) },
            title = { Text("Draw offered") }, text = { Text("Your opponent offers a draw.") },
            confirmButton = { TextButton({ vm.answerDraw(true) }) { Text("Accept") } },
            dismissButton = { TextButton({ vm.answerDraw(false) }) { Text("Decline") } })
        if (confirmResign) AlertDialog(onDismissRequest = { confirmResign = false }, title = { Text("Resign this game?") },
            confirmButton = { TextButton({ confirmResign = false; vm.resign() }) { Text("Resign", color = VColors.Bad) } },
            dismissButton = { TextButton({ confirmResign = false }) { Text("Keep playing") } })
        pendingAssist?.let { action ->
            AlertDialog(onDismissRequest = { pendingAssist = null }, title = { Text("Make this game unrated?") },
                text = { Text("Using a hint or takeback makes this game unrated: it won't change your ${vm.difficulty.title} · ${vm.timeControl.format.title} Elo.") },
                confirmButton = { TextButton({ pendingAssist = null; action() }) { Text("Continue") } },
                dismissButton = { TextButton({ pendingAssist = null }) { Text("Keep it rated") } })
        }
        if (confirmLeave) AlertDialog(onDismissRequest = { confirmLeave = false }, title = { Text("Leave the game?") },
            text = { Text(if (vm.mode == GameMode.ONLINE) "Leaving counts as a resignation." else "Your game is saved. Resume it any time from the Play tab.") },
            confirmButton = { TextButton({ confirmLeave = false; if (vm.mode == GameMode.ONLINE) vm.resign(); exit() }) { Text("Leave", color = VColors.Bad) } },
            dismissButton = { TextButton({ confirmLeave = false }) { Text("Stay") } })
        if (showChat) ChatSheet(vm) { showChat = false }

        val outcome = vm.outcome
        val won = outcome != null && outcome.winner != null && (vm.playerColor == null || outcome.winner == vm.playerColor)
        Confetti(if (won) vm.savedGameId ?: 1L else null)
        var showResult by remember(outcome) { mutableStateOf(false) }
        LaunchedEffect(outcome) { if (outcome != null) { delay(700); showResult = true } }
        AnimatedVisibility(outcome != null && showResult && !resultDismissed, enter = fadeIn(tween(250)), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                ResultCard(vm, won, onReview = { vm.savedGameId?.let(onReview) }, onRematch = { vm.rematch() },
                    onHome = { exit() }, onClose = { resultDismissed = true })
            }
        }
    }
}

@Composable
private fun TopBar(vm: GameViewModel, onBack: () -> Unit) {
    val v = vm.version
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = VColors.Text) }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(when (vm.mode) { GameMode.ENGINE -> "vs ${BotPersonas.of(vm.difficulty.level).name}"; GameMode.LOCAL -> "Pass & Play"; GameMode.ONLINE -> "Online" },
                    style = MaterialTheme.typography.titleMedium, color = VColors.Text)
                Spacer(Modifier.width(8.dp))
                Text("${vm.timeControl.format.title} · ${vm.timeControl.label}", color = VColors.TextDim, fontSize = 12.sp)
                if (vm.mode == GameMode.ENGINE) {
                    Spacer(Modifier.width(6.dp))
                    Text(if (vm.rated) "RATED" else "UNRATED", fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        color = if (vm.rated) VColors.Good else VColors.TextDim,
                        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(VColors.SurfaceHi).padding(horizontal = 5.dp, vertical = 1.dp))
                }
            }
            v
            Text(vm.opening?.display ?: "Starting position", color = VColors.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (vm.evalAvailable) IconButton(onClick = { vm.toggleEval() }) {
            Icon(Icons.Filled.Insights, if (vm.showEval) "Hide evaluation bar" else "Show evaluation bar", tint = if (vm.showEval) VColors.Accent else VColors.TextDim)
        }
        IconButton(onClick = { vm.flipped = !vm.flipped }) { Icon(Icons.Filled.SwapVert, "Flip board", tint = VColors.TextDim) }
    }
}

@Composable
private fun avatarFor(vm: GameViewModel, color: PieceColor): (@Composable () -> Unit)? = when (vm.mode) {
    GameMode.ENGINE -> if (color == vm.playerColor) ({ PlayerAvatar(40.dp) }) else ({ BotAvatar(vm.difficulty.level, 40.dp, showLevel = false) })
    GameMode.ONLINE -> if (color == vm.playerColor) ({ PlayerAvatar(40.dp) })
        else ({ InitialAvatar(if (color == PieceColor.WHITE) vm.whiteName else vm.blackName, 40.dp) })
    GameMode.LOCAL -> null
}

@Composable
private fun BoardColumn(vm: GameViewModel, flipped: Boolean, flipRotation: Float) {
    val settings by Prefs.settings.collectAsState()
    val v = vm.version
    val topColor = if (flipped) PieceColor.WHITE else PieceColor.BLACK
    val bottomColor = topColor.opposite()
    val material = vm.model.materialDiff()
    val timed = !vm.timeControl.isUnlimited
    PlayerStrip(if (topColor == PieceColor.WHITE) vm.whiteName else vm.blackName, topColor,
        if (timed) (if (topColor == PieceColor.WHITE) vm.whiteMs else vm.blackMs) else null,
        vm.outcome == null && vm.activeColor == topColor, vm.model.capturedBy(topColor),
        if (topColor == PieceColor.WHITE) material else -material,
        thinking = vm.engineThinking && vm.activeColor == topColor, avatar = avatarFor(vm, topColor))

    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 2.dp, vertical = 2.dp)
        .graphicsLayer { rotationY = flipRotation; cameraDistance = 14f * density }) {
        if (vm.showEval && vm.evalAvailable) EvalBar(vm.displayEval, flipped, Modifier.padding(end = 3.dp), width = 10.dp, showLabel = false)
        Box(Modifier.weight(1f)) {
            v
            val premoveMarks = listOfNotNull(vm.premove?.first, vm.premove?.second).map { SquareMark(it, Color(0x887B61FF)) }
            val confirmArrow = vm.pendingConfirm?.let { BoardArrow(sqFromName(it.substring(0, 2)), sqFromName(it.substring(2, 4)), VColors.Accent.copy(alpha = 0.8f)) }
            ChessBoard(
                pieces = vm.displayPieces, flipped = flipped, boardTheme = BoardThemes.of(settings.boardTheme), pieceTheme = PieceThemes.of(settings.pieceTheme),
                selected = vm.selected ?: vm.premoveSelected,
                legalTargets = if (!settings.showLegal) emptyList() else if (vm.premoveSelected != null) vm.premoveTargets else vm.legalTargets,
                lastMove = if (settings.showLastMove) vm.displayLastMove else null, checkSquare = vm.checkSquare,
                arrows = listOfNotNull(vm.hintArrow, confirmArrow), marks = premoveMarks, showCoords = settings.showCoords,
                draggable = vm.draggableColor, burst = vm.burst, shakeKey = vm.shakeKey,
                animMs = (240 / settings.animSpeed).toInt(),
                onSquareTap = vm::onSquareTap, onDragStart = vm::onDragStart, onDrop = vm::onDrop,
            )
        }
    }

    PlayerStrip(if (bottomColor == PieceColor.WHITE) vm.whiteName else vm.blackName, bottomColor,
        if (timed) (if (bottomColor == PieceColor.WHITE) vm.whiteMs else vm.blackMs) else null,
        vm.outcome == null && vm.activeColor == bottomColor, vm.model.capturedBy(bottomColor),
        if (bottomColor == PieceColor.WHITE) material else -material,
        thinking = vm.engineThinking && vm.activeColor == bottomColor, avatar = avatarFor(vm, bottomColor))
}

// ---------------- panel: Moves / Analysis / Info ----------------

@Composable
private fun GamePanel(vm: GameViewModel, modifier: Modifier) {
    var tab by remember { mutableIntStateOf(0) }
    Column(modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).clip(RoundedCornerShape(14.dp))
        .background(VColors.Surface).border(1.dp, VColors.Outline, RoundedCornerShape(14.dp))) {
        Row(Modifier.fillMaxWidth().padding(4.dp)) {
            listOf("Moves", "Analysis", "Info").forEachIndexed { i, t ->
                val sel = i == tab
                Box(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (sel) VColors.SurfaceHi else Color.Transparent)
                    .clickable { tab = i }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Text(t, color = if (sel) VColors.Text else VColors.TextDim, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal, fontSize = 14.sp)
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp)) {
            when (tab) {
                0 -> MovesTab(vm)
                1 -> AnalysisTab(vm)
                else -> InfoTab(vm)
            }
        }
    }
}

@Composable
private fun MovesTab(vm: GameViewModel) {
    val v = vm.version
    val plies = vm.model.plies
    val whiteFirst = plies.firstOrNull()?.moved?.color != PieceColor.BLACK
    val rows = remember(v) {
        val list = mutableListOf<Pair<Int?, Int?>>()   // (white ply index, black ply index)
        var i = 0
        if (!whiteFirst && plies.isNotEmpty()) { list += null to 0; i = 1 }
        while (i < plies.size) { list += i to (if (i + 1 < plies.size) i + 1 else null); i += 2 }
        list
    }
    val state = rememberLazyListState()
    val current = vm.viewPly ?: (plies.size - 1)
    LaunchedEffect(plies.size, vm.viewPly) { if (rows.isNotEmpty()) state.animateScrollToItem(rows.indexOfFirst { it.first == current || it.second == current }.coerceAtLeast(0)) }
    if (plies.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { StatusText(vm) }
        return
    }
    Column {
        Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) { StatusText(vm) }
        LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
            items(rows.size) { r ->
                val (w, b) = rows[r]
                Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${r + 1}.", color = VColors.TextDim, fontSize = 13.sp, modifier = Modifier.width(34.dp))
                    MoveCell(vm, w, current, Modifier.weight(1f))
                    MoveCell(vm, b, current, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MoveCell(vm: GameViewModel, i: Int?, current: Int, modifier: Modifier) {
    if (i == null) { Spacer(modifier); return }
    val ply = vm.model.plies[i]
    val sel = i == current
    val cls = if (vm.showEval && vm.evalAvailable) vm.ratingAt(i) else null
    Row(modifier.padding(end = 6.dp).clip(RoundedCornerShape(8.dp)).background(if (sel) VColors.AccentSoft else Color.Transparent)
        .clickable { vm.goToPly(i) }.padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(ply.san, color = if (sel) VColors.Accent else VColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
        if (cls != null && (cls.ordinal >= com.vchess.app.analysis.MoveClass.INACCURACY.ordinal || cls == com.vchess.app.analysis.MoveClass.BRILLIANT || cls == com.vchess.app.analysis.MoveClass.GREAT)) {
            Spacer(Modifier.width(4.dp))
            Box(Modifier.size(15.dp).clip(CircleShape).background(Color(cls.color)), contentAlignment = Alignment.Center) {
                Text(cls.symbol, color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Black)
            }
        }
        val t = vm.moveTimes.getOrNull(i)
        if (t != null && t > 0 && !vm.timeControl.isUnlimited) {
            Spacer(Modifier.weight(1f))
            Text("%.1fs".format(t / 1000.0), color = VColors.TextDim, fontSize = 10.sp)
        }
    }
}

@Composable
private fun AnalysisTab(vm: GameViewModel) {
    val v = vm.version
    when {
        !vm.evalAvailable -> Centered("Engine analysis is turned off in online games, for fair play.")
        !vm.showEval -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("Live Stockfish analysis is off.", color = VColors.TextDim, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            GlowButton("Turn on analysis") { vm.toggleEval() }
        }
        else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            MoveRatingChip(vm)
            Spacer(Modifier.height(6.dp))
            val history = vm.evalHistory
            if (history.size >= 2) EvalGraph(history, (vm.viewPly?.plus(1) ?: vm.model.plies.size).coerceAtMost(history.lastIndex), modifier = Modifier.height(80.dp)) { vm.goToPly(it - 1) }
            Text("Stockfish · top lines", color = VColors.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
            val lines = vm.topLines
            if (lines.isEmpty() || vm.topLinesFen != vm.model.fen) {
                Row(verticalAlignment = Alignment.CenterVertically) { ThinkingDots(); Spacer(Modifier.width(8.dp)); Text(if (vm.isMyTurn || vm.mode == GameMode.LOCAL) "Thinking…" else "Waiting for your turn…", color = VColors.TextDim, fontSize = 13.sp) }
            } else lines.forEachIndexed { i, l ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(56.dp).clip(RoundedCornerShape(6.dp)).background(if (l.eval.score >= 0) Color(0xFFF2F2F2) else Color(0xFF2B2B2B)).padding(vertical = 3.dp), contentAlignment = Alignment.Center) {
                        Text(l.eval.display, color = if (l.eval.score >= 0) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(vm.pvToSan(vm.topLinesFen, l.pv), color = if (i == 0) VColors.Text else VColors.TextDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun InfoTab(vm: GameViewModel) {
    val v = vm.version
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
        InfoRow("Opening", vm.opening?.display ?: "—")
        InfoRow("Mode", when (vm.mode) { GameMode.ENGINE -> "vs ${BotPersonas.of(vm.difficulty.level).name} (${vm.difficulty.title}, ~${vm.difficulty.elo})"; GameMode.LOCAL -> "Pass & Play"; GameMode.ONLINE -> "Online room" })
        InfoRow("Time control", "${vm.timeControl.format.title} · ${vm.timeControl.label}")
        if (vm.mode == GameMode.ENGINE) InfoRow("Rated", if (vm.rated) "Yes" else "No (hint or takeback used)")
        InfoRow("Material", vm.model.materialDiff().let { if (it == 0) "Equal" else if (it > 0) "White +$it" else "Black +${-it}" })
        listOf(PieceColor.WHITE, PieceColor.BLACK).forEach { c ->
            val caps = vm.model.capturedBy(c)
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (c == PieceColor.WHITE) "White took" else "Black took", color = VColors.TextDim, fontSize = 13.sp, modifier = Modifier.width(96.dp))
                if (caps.isEmpty()) Text("—", color = VColors.TextDim)
                caps.forEach { PieceIcon((if (c == PieceColor.WHITE) "b" else "w") + it.symbol(), 20.dp) }
            }
        }
        if (!vm.timeControl.isUnlimited && vm.moveTimes.isNotEmpty()) {
            listOf(PieceColor.WHITE, PieceColor.BLACK).forEach { c ->
                val mine = vm.model.plies.indices.filter { vm.model.plies[it].moved.color == c }.mapNotNull { vm.moveTimes.getOrNull(it) }.filter { it > 0 }
                if (mine.isNotEmpty()) InfoRow("${if (c == PieceColor.WHITE) "White" else "Black"} avg / longest", "%.1fs / %.1fs".format(mine.average() / 1000, mine.max() / 1000.0))
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Text(label, color = VColors.TextDim, fontSize = 13.sp, modifier = Modifier.width(140.dp))
        Text(value, color = VColors.Text, fontSize = 13.sp)
    }
}

@Composable
private fun Centered(text: String) = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    Text(text, color = VColors.TextDim, fontSize = 13.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
}

@Composable
private fun StatusText(vm: GameViewModel) {
    vm.version
    val o = vm.outcome
    val text = when {
        o != null -> "${vm.resultTitle()} · ${o.reason.label}"
        vm.viewPly != null -> "Viewing move ${vm.viewPly!! + 1} · tap the board to return"
        vm.premove != null -> "Pre-move queued · tap the board to cancel"
        vm.drill != null && vm.isMyTurn -> "Drill: ${if (vm.drill!!.goal == "win") "win the game" else "hold the draw"} · ${vm.drill!!.title}"
        vm.engineThinking && vm.mode == GameMode.ENGINE && !vm.isMyTurn -> "${BotPersonas.of(vm.difficulty.level).name} is thinking…"
        vm.checkSquare != null -> "Check! ${if (vm.activeColor == PieceColor.WHITE) "White" else "Black"} must respond"
        vm.mode == GameMode.LOCAL || vm.isMyTurn -> "${if (vm.activeColor == PieceColor.WHITE) "White" else "Black"} to move"
        vm.canPremove -> "Opponent's turn · you can pre-move"
        else -> "Waiting for opponent…"
    }
    Text(text, color = if (vm.checkSquare != null && o == null) VColors.Bad else VColors.TextDim, fontSize = 13.sp)
}

/** Stockfish's verdict on the move that led to the position on screen, e.g. "12. Nf3 ★ Best +0.4". */
@Composable
private fun MoveRatingChip(vm: GameViewModel) {
    vm.version
    val rating = vm.shownMoveRating
    val eval = vm.displayEval
    Row(Modifier.clip(RoundedCornerShape(10.dp)).background(VColors.SurfaceHi).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (rating != null) {
            val (cls, ply) = rating
            val idx = vm.model.plies.indexOf(ply)
            Text("${idx / 2 + 1}${if (ply.moved.color == PieceColor.WHITE) "." else "..."} ${ply.san}", color = VColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(18.dp).clip(CircleShape).background(Color(cls.color)), contentAlignment = Alignment.Center) {
                Text(cls.symbol, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Black)
            }
            Spacer(Modifier.width(6.dp))
            Text(cls.label, color = Color(cls.color), fontWeight = FontWeight.Bold, fontSize = 14.sp)
        } else Text(if (vm.model.plies.isEmpty()) "Evaluating…" else "Rating move…", color = VColors.TextDim, fontSize = 13.sp)
        if (eval != null) { Spacer(Modifier.width(10.dp)); Text(eval.display, color = VColors.Text, fontWeight = FontWeight.Black, fontSize = 14.sp) }
    }
}

// ---------------- actions ----------------

@Composable
private fun ActionArea(vm: GameViewModel, onResign: () -> Unit, onChat: () -> Unit, onAssist: (() -> Unit) -> Unit) {
    val pending = vm.pendingConfirm
    if (pending != null) {
        val san = remember(pending, vm.version) { vm.model.sanOf(pending) ?: pending }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlowButton("Cancel", Modifier.weight(1f), brush = VColors.neutralBrush) { vm.cancelPending() }
            GlowButton("Play $san", Modifier.weight(2f)) { vm.confirmPending() }
        }
        return
    }
    val over = vm.outcome != null
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp).clip(RoundedCornerShape(14.dp))
        .background(VColors.Surface).border(1.dp, VColors.Outline, RoundedCornerShape(14.dp)).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly) {
        CtrlButton(Icons.Filled.ChevronLeft, "Back") { vm.stepBack() }
        CtrlButton(Icons.Filled.ChevronRight, "Forward", enabled = vm.viewPly != null) { vm.stepForward() }
        if (vm.mode != GameMode.ONLINE) {
            CtrlButton(Icons.Filled.Lightbulb, "Hint", enabled = !over && vm.isMyTurn, tint = VColors.Warn) { onAssist { vm.requestHint() } }
            CtrlButton(Icons.AutoMirrored.Filled.Undo, "Undo", enabled = !over && vm.model.plies.isNotEmpty()) { onAssist { vm.takeBack() } }
        } else CtrlButton(Icons.AutoMirrored.Filled.Chat, "Chat", tint = VColors.Accent) { onChat() }
        CtrlButton(Icons.Filled.Handshake, "Draw", enabled = !over && vm.model.plies.size >= 2) { vm.offerDraw() }
        CtrlButton(Icons.Filled.Flag, "Resign", enabled = !over && vm.model.plies.isNotEmpty(), tint = VColors.Bad) { onResign() }
    }
}

private val VColors.Warn: Color get() = palette.warn

@Composable
private fun CtrlButton(icon: ImageVector, label: String, enabled: Boolean = true, tint: Color = VColors.Text, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = enabled) { onClick() }.padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, tint = if (enabled) tint else tint.copy(alpha = 0.3f))
        Text(label, fontSize = 10.sp, color = if (enabled) VColors.TextDim else VColors.TextDim.copy(alpha = 0.3f))
    }
}

// ---------------- overlays ----------------

@Composable
private fun PromotionPicker(vm: GameViewModel) {
    vm.promotionPending ?: return
    val color = vm.activeColor
    Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable { vm.choosePromotion(null) }, contentAlignment = Alignment.Center) {
        GlassCard {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Promote to", style = MaterialTheme.typography.titleLarge, color = VColors.Text)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(PieceType.QUEEN to "Q", PieceType.ROOK to "R", PieceType.BISHOP to "B", PieceType.KNIGHT to "N").forEachIndexed { i, (t, s) ->
                        var appear by remember { mutableStateOf(false) }
                        LaunchedEffect(Unit) { delay(i * 50L); appear = true }
                        AnimatedVisibility(appear, enter = scaleIn(spring(0.5f, 500f)) + fadeIn()) {
                            Box(Modifier.size(68.dp).clip(RoundedCornerShape(14.dp)).background(VColors.SurfaceHi)
                                .border(1.5.dp, VColors.Outline, RoundedCornerShape(14.dp))
                                .clickable { vm.choosePromotion(t) }, contentAlignment = Alignment.Center) {
                                PieceIcon((if (color == PieceColor.WHITE) "w" else "b") + s, 56.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.Toast(vm: GameViewModel) {
    val toast = vm.toast
    var visible by remember(toast) { mutableStateOf(toast != null) }
    LaunchedEffect(toast) { if (toast != null) { delay(2600); visible = false } }
    AnimatedVisibility(visible, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 56.dp),
        enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
        Box(Modifier.clip(RoundedCornerShape(12.dp)).background(VColors.SurfaceHi).border(1.dp, VColors.Outline, RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 10.dp)) { Text(toast?.second ?: "", color = VColors.Text) }
    }
}

@Composable
private fun ResultCard(vm: GameViewModel, won: Boolean, onReview: () -> Unit, onRematch: () -> Unit, onHome: () -> Unit, onClose: () -> Unit) {
    val scale = remember { Animatable(0.85f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, spring(0.6f, 400f)) }
    val o = vm.outcome ?: return
    GlassCard(Modifier.padding(24.dp).widthIn340().graphicsLayer { scaleX = scale.value; scaleY = scale.value }) {
        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (vm.mode == GameMode.ENGINE) BotAvatar(vm.difficulty.level, 64.dp)
            else Text(if (won) "🏆" else if (o.winner == null) "🤝" else "♟", fontSize = 48.sp)
            Spacer(Modifier.height(8.dp))
            Text(vm.resultTitle(), style = MaterialTheme.typography.headlineMedium, color = VColors.Text)
            Text("${o.reason.label} · ${o.resultString}", color = VColors.TextDim)
            if (vm.mode == GameMode.ENGINE) {
                val p = BotPersonas.of(vm.difficulty.level)
                Text("${p.name}: " + when { o.winner == null -> "A fair result. Again?"; won -> "Well played. You earned that one."; else -> "Good game! Want a rematch?" },
                    color = VColors.TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            }
            vm.drill?.let { d ->
                Text(if (vm.drillPassed == true) "Endgame drill \"${d.title}\" complete." else "Tip: ${d.tip}", color = VColors.Text, fontSize = 13.sp,
                    modifier = Modifier.padding(top = 6.dp))
            }
            if (vm.mode == GameMode.ENGINE && !vm.rated && vm.drill == null) Text("Unrated game (hint, takeback or custom position)", color = VColors.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            vm.ratedResult?.let { r ->
                Spacer(Modifier.height(12.dp))
                Row(Modifier.clip(RoundedCornerShape(10.dp)).background(VColors.SurfaceHi).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${vm.timeControl.format.title} Elo ", color = VColors.TextDim, fontSize = 13.sp)
                    Text("${r.ratingAfter}", color = VColors.Text, fontWeight = FontWeight.Black, fontSize = 18.sp)
                    Text(if (r.delta >= 0) "  ▲ +${r.delta}" else "  ▼ ${r.delta}", color = if (r.delta >= 0) VColors.Good else VColors.Bad, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
            Spacer(Modifier.height(18.dp))
            if (vm.savedGameId != null) GlowButton("Review with AI Coach", Modifier.fillMaxWidth(), onClick = onReview)
            Spacer(Modifier.height(8.dp))
            GlowButton(if (vm.mode == GameMode.ONLINE && vm.rematchOffered) "Accept rematch" else if (vm.drill != null) "Try the drill again" else "Rematch", Modifier.fillMaxWidth(), brush = VColors.neutralBrush, onClick = onRematch)
            Row {
                TextButton(onClick = onClose) { Text("View board", color = VColors.TextDim) }
                TextButton(onClick = onHome) { Text("Home", color = VColors.TextDim) }
            }
        }
    }
}

private fun Modifier.widthIn340() = this.then(Modifier.width(340.dp))

/** Online connection status: our own reconnect, or the opponent having dropped. */
@Composable
private fun ConnectionBanner(vm: GameViewModel) {
    val connected by OnlineSession.connection.collectAsState()
    val text = when {
        !connected -> "Connection lost: reconnecting…"
        vm.opponentDisconnected -> "Opponent disconnected: waiting for them to reconnect…"
        else -> return
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp).clip(RoundedCornerShape(10.dp))
        .background(VColors.palette.warn.copy(alpha = 0.18f)).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        ThinkingDots()
        Spacer(Modifier.width(8.dp))
        Text(text, color = VColors.Text, fontSize = 13.sp)
    }
}

@Composable
private fun ChatSheet(vm: GameViewModel, onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val quick = listOf("Good luck! 🍀", "Nice move! 👏", "Oops 😅", "Good game 🤝", "Rematch? 🔁")
    Box(Modifier.fillMaxSize().background(Color(0x88000000)).clickable { onClose() }, contentAlignment = Alignment.BottomCenter) {
        GlassCard(Modifier.fillMaxWidth().padding(10.dp).navigationBarsPadding().clickable(enabled = false) {}) {
            Column(Modifier.padding(14.dp)) {
                Text("Chat with ${if (vm.playerColor == PieceColor.WHITE) vm.blackName else vm.whiteName}", color = VColors.Text, fontWeight = FontWeight.Bold)
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 220.dp)) {
                    items(vm.chat) { c ->
                        Text("${if (c.fromMe) "You" else c.name}: ${c.text}", color = if (c.fromMe) VColors.Accent else VColors.Text, modifier = Modifier.padding(vertical = 3.dp))
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(quick) { q -> Box(Modifier.clip(RoundedCornerShape(10.dp)).background(VColors.SurfaceHi).clickable { vm.sendChat(q) }.padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Text(q, color = VColors.Text, fontSize = 12.sp) } }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(text, { text = it.take(200) }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Message") })
                    Spacer(Modifier.width(8.dp))
                    GlowButton("Send") { vm.sendChat(text); text = "" }
                }
            }
        }
    }
}
