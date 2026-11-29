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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.data.Prefs
import com.vchess.app.game.GameMode
import com.vchess.app.game.GameViewModel
import com.vchess.app.ui.board.BoardThemes
import com.vchess.app.ui.board.ChessBoard
import com.vchess.app.ui.board.PieceThemes
import com.vchess.app.ui.components.AnimatedBackground
import com.vchess.app.ui.components.Confetti
import com.vchess.app.ui.components.GlassCard
import com.vchess.app.ui.components.GlowButton
import com.vchess.app.ui.components.PieceIcon
import com.vchess.app.ui.components.PlayerStrip
import com.vchess.app.ui.components.EvalBar
import com.vchess.app.ui.components.ShimmerText
import com.vchess.app.ui.theme.VColors
import io.github.alluhemanth.chess.core.piece.PieceColor
import io.github.alluhemanth.chess.core.piece.PieceType
import kotlinx.coroutines.delay

@Composable
fun GameScreen(vm: GameViewModel, onExit: () -> Unit, onReview: (Long) -> Unit) {
    val settings by Prefs.settings.collectAsState()
    val boardTheme = BoardThemes.of(settings.boardTheme)
    val pieceTheme = PieceThemes.of(settings.pieceTheme)
    var confirmResign by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var showChat by remember { mutableStateOf(false) }
    var resultDismissed by remember(vm.savedGameId, vm.outcome) { mutableStateOf(false) }
    val v = vm.version

    var pendingAssist by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun exit() { if (vm.mode == GameMode.ONLINE) vm.leaveOnline() else vm.persist(); onExit() }
    // Save when the app goes to the background; heal the online connection when it comes back.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            when (e) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> vm.persist()
                androidx.lifecycle.Lifecycle.Event.ON_START -> com.vchess.app.online.OnlineSession.ensureConnected()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    BackHandler { if (vm.outcome == null && vm.model.plies.isNotEmpty()) confirmLeave = true else exit() }

    // 3D card-flip when the board orientation changes
    val flipRot = remember { Animatable(0f) }
    var shownFlipped by remember { mutableStateOf(vm.flipped) }
    LaunchedEffect(vm.flipped) {
        if (shownFlipped != vm.flipped) {
            flipRot.animateTo(90f, tween(220, easing = FastOutSlowInEasing))
            shownFlipped = vm.flipped
            flipRot.snapTo(-90f)
            flipRot.animateTo(0f, spring(0.6f, 300f))
        }
    }

    val topColor = if (shownFlipped) PieceColor.WHITE else PieceColor.BLACK
    val bottomColor = topColor.opposite()
    val material = vm.model.materialDiff()
    val timed = !vm.timeControl.isUnlimited

    AnimatedBackground(pieces = false) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { if (vm.outcome == null && vm.model.plies.isNotEmpty()) confirmLeave = true else exit() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = VColors.Text)
                }
                Column(Modifier.weight(1f)) {
                    Text(when (vm.mode) { GameMode.ENGINE -> "vs ${vm.difficulty.title}"; GameMode.LOCAL -> "Pass & Play"; GameMode.ONLINE -> "Online" },
                        style = MaterialTheme.typography.titleMedium, color = VColors.Text)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${vm.timeControl.format.title} • ${vm.timeControl.label}", color = VColors.Gold, fontSize = 12.sp)
                        if (vm.mode == GameMode.ENGINE) {
                            Spacer(Modifier.width(6.dp))
                            Text(if (vm.rated) "RATED" else "UNRATED", fontSize = 10.sp, fontWeight = FontWeight.Bold,
                                color = if (vm.rated) Color(0xFF0AAC23) else VColors.TextDim,
                                modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color(0x22FFFFFF)).padding(horizontal = 5.dp, vertical = 1.dp))
                        }
                    }
                    v
                    vm.opening?.let { Text(it.display, color = VColors.Teal, fontSize = 11.sp, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
                }
                if (vm.evalAvailable) IconButton(onClick = { vm.toggleEval() }) {
                    Icon(Icons.Filled.Insights, if (vm.showEval) "Hide evaluation bar" else "Show evaluation bar",
                        tint = if (vm.showEval) VColors.Gold else VColors.TextDim)
                }
                IconButton(onClick = { vm.flipped = !vm.flipped }) { Icon(Icons.Filled.SwapVert, "Flip board", tint = VColors.Text) }
            }

            if (vm.mode == GameMode.ONLINE && vm.outcome == null) ConnectionBanner(vm)

            PlayerStrip(if (topColor == PieceColor.WHITE) vm.whiteName else vm.blackName, topColor,
                if (timed) (if (topColor == PieceColor.WHITE) vm.whiteMs else vm.blackMs) else null,
                vm.outcome == null && vm.activeColor == topColor, vm.model.capturedBy(topColor),
                if (topColor == PieceColor.WHITE) material else -material,
                thinking = vm.engineThinking && vm.activeColor == topColor)

            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 2.dp, vertical = 4.dp)
                .graphicsLayer { rotationY = flipRot.value; cameraDistance = 14f * density }) {
                v
                // Live Stockfish evaluation bar (engine & local games only)
                if (vm.showEval && vm.evalAvailable) EvalBar(vm.displayEval, shownFlipped, Modifier.padding(end = 3.dp), width = 10.dp, showLabel = false)
                Box(Modifier.weight(1f)) { ChessBoard(
                    pieces = vm.displayPieces, flipped = shownFlipped, boardTheme = boardTheme, pieceTheme = pieceTheme,
                    selected = vm.selected, legalTargets = if (settings.showLegal) vm.legalTargets else emptyList(),
                    lastMove = if (settings.showLastMove) vm.displayLastMove else null, checkSquare = vm.checkSquare,
                    arrows = listOfNotNull(vm.hintArrow), showCoords = settings.showCoords,
                    draggable = if (vm.isMyTurn) vm.activeColor else null, burst = vm.burst, shakeKey = vm.shakeKey,
                    animMs = (240 / settings.animSpeed).toInt(),
                    onSquareTap = vm::onSquareTap, onDragStart = vm::onDragStart, onDrop = vm::onDrop,
                ) }
            }

            PlayerStrip(if (bottomColor == PieceColor.WHITE) vm.whiteName else vm.blackName, bottomColor,
                if (timed) (if (bottomColor == PieceColor.WHITE) vm.whiteMs else vm.blackMs) else null,
                vm.outcome == null && vm.activeColor == bottomColor, vm.model.capturedBy(bottomColor),
                if (bottomColor == PieceColor.WHITE) material else -material,
                thinking = vm.engineThinking && vm.activeColor == bottomColor)

            MoveStrip(vm)
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (vm.showEval && vm.evalAvailable) MoveRatingChip(vm)
                    Spacer(Modifier.height(8.dp))
                    StatusLine(vm)
                }
            }
            ControlBar(vm, onResign = { confirmResign = true }, onChat = { showChat = true },
                onAssist = { action -> if (vm.assistanceCostsRating) pendingAssist = action else action() })
        }

        // Promotion picker
        vm.promotionPending?.let {
            val color = vm.activeColor
            Box(Modifier.fillMaxSize().background(Color(0xAA000000)).clickable { vm.choosePromotion(null) }, contentAlignment = Alignment.Center) {
                GlassCard {
                    Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Promote to", style = MaterialTheme.typography.titleLarge, color = VColors.Text)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf(PieceType.QUEEN to "Q", PieceType.ROOK to "R", PieceType.BISHOP to "B", PieceType.KNIGHT to "N").forEachIndexed { i, (t, s) ->
                                var appear by remember { mutableStateOf(false) }
                                LaunchedEffect(Unit) { delay(i * 60L); appear = true }
                                AnimatedVisibility(appear, enter = scaleIn(spring(0.45f, 500f)) + fadeIn()) {
                                    Box(Modifier.size(70.dp).clip(RoundedCornerShape(16.dp))
                                        .background(Brush.verticalGradient(listOf(Color(0x44FFFFFF), Color(0x11FFFFFF))))
                                        .border(1.dp, VColors.Gold, RoundedCornerShape(16.dp))
                                        .clickable { vm.choosePromotion(t) }, contentAlignment = Alignment.Center) {
                                        PieceIcon((if (color == PieceColor.WHITE) "w" else "b") + s, 58.dp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Toast
        val toast = vm.toast
        var toastVisible by remember(toast) { mutableStateOf(toast != null) }
        LaunchedEffect(toast) { if (toast != null) { delay(2600); toastVisible = false } }
        AnimatedVisibility(toastVisible, Modifier.align(Alignment.TopCenter).padding(top = 70.dp),
            enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            Box(Modifier.clip(RoundedCornerShape(50)).background(Color(0xEE2A2638)).border(1.dp, VColors.Gold, RoundedCornerShape(50))
                .padding(horizontal = 18.dp, vertical = 10.dp)) { Text(toast?.second ?: "", color = VColors.Text) }
        }

        // Online draw offer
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
            text = { Text(if (vm.mode == GameMode.ONLINE) "Leaving counts as a resignation." else "Your game is saved. Resume it any time from the home screen.") },
            confirmButton = { TextButton({ confirmLeave = false; if (vm.mode == GameMode.ONLINE) vm.resign(); exit() }) { Text("Leave", color = VColors.Bad) } },
            dismissButton = { TextButton({ confirmLeave = false }) { Text("Stay") } })

        if (showChat) ChatSheet(vm) { showChat = false }

        // Result overlay
        val outcome = vm.outcome
        val won = outcome != null && (vm.playerColor == null && outcome.winner != null || outcome.winner == vm.playerColor && outcome.winner != null)
        Confetti(if (won) vm.savedGameId ?: 1L else null)
        var showResult by remember(outcome) { mutableStateOf(false) }
        LaunchedEffect(outcome) { if (outcome != null) { delay(700); showResult = true } }
        AnimatedVisibility(outcome != null && showResult && !resultDismissed, enter = fadeIn(tween(300)), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
                ResultCard(vm, won, onReview = { vm.savedGameId?.let(onReview) }, onRematch = { vm.rematch() },
                    onHome = { exit() }, onClose = { resultDismissed = true })
            }
        }
    }
}

@Composable
private fun ResultCard(vm: GameViewModel, won: Boolean, onReview: () -> Unit, onRematch: () -> Unit, onHome: () -> Unit, onClose: () -> Unit) {
    val scale = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, spring(0.45f, 300f)) }
    val o = vm.outcome ?: return
    GlassCard(Modifier.padding(28.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value },
        glow = if (won) VColors.goldBrush else if (o.winner == null) VColors.tealBrush else VColors.emberBrush) {
        Column(Modifier.background(Color(0xCC15121C)).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (won) "🏆" else if (o.winner == null) "🤝" else "♟", fontSize = 56.sp)
            ShimmerText(vm.resultTitle(), MaterialTheme.typography.headlineMedium.copy(fontSize = 34.sp))
            Text("${o.reason.label} • ${o.resultString}", color = VColors.TextDim)
            if (vm.mode == GameMode.ENGINE && !vm.rated) Text("Unrated game (hint or takeback used)", color = VColors.TextDim, fontSize = 12.sp,
                modifier = Modifier.padding(top = 6.dp))
            vm.ratedResult?.let { r ->
                Spacer(Modifier.height(10.dp))
                Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0x22FFFFFF)).padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("${vm.difficulty.title} · ${vm.timeControl.format.title} Elo ", color = VColors.TextDim, fontSize = 13.sp)
                    Text("${r.ratingAfter}", color = VColors.Gold, fontWeight = FontWeight.Black, fontSize = 16.sp)
                    Text(if (r.delta >= 0) "  ▲ +${r.delta}" else "  ▼ ${r.delta}",
                        color = if (r.delta >= 0) Color(0xFF0AAC23) else Color(0xFFDC3C3D), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text("${vm.model.plies.size / 2 + vm.model.plies.size % 2} moves${if (vm.hintsUsed > 0) " • ${vm.hintsUsed} hints" else ""}",
                color = VColors.TextDim, fontSize = 12.sp)
            Spacer(Modifier.height(18.dp))
            if (vm.savedGameId != null) GlowButton("✨  Review with AI Coach", Modifier.fillMaxWidth(), brush = VColors.violetBrush, textColor = Color.White, onClick = onReview)
            Spacer(Modifier.height(10.dp))
            GlowButton(if (vm.mode == GameMode.ONLINE && vm.rematchOffered) "Accept Rematch" else "Rematch", Modifier.fillMaxWidth(), onClick = onRematch)
            Spacer(Modifier.height(6.dp))
            Row {
                TextButton(onClick = onClose) { Text("View board", color = VColors.TextDim) }
                TextButton(onClick = onHome) { Text("Home", color = VColors.TextDim) }
            }
        }
    }
}

@Composable
private fun MoveStrip(vm: GameViewModel) {
    val plies = vm.model.plies
    val state = rememberLazyListState()
    val v = vm.version
    LaunchedEffect(plies.size, vm.viewPly) {
        val target = vm.viewPly ?: (plies.size - 1)
        if (target >= 0) state.animateScrollToItem(target.coerceAtLeast(0))
    }
    LazyRow(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 6.dp), state = state,
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        v
        if (plies.isEmpty()) item { Text("Make your first move", color = VColors.TextDim, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 8.dp)) }
        itemsIndexed(plies) { i, p ->
            val current = (vm.viewPly ?: (plies.size - 1)) == i
            val whiteMove = p.moved.color == PieceColor.WHITE
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (whiteMove || i == 0) Text("${i / 2 + 1}.${if (!whiteMove) ".." else ""}",
                    color = VColors.TextDim, fontSize = 12.sp, modifier = Modifier.padding(end = 2.dp))
                Box(Modifier.clip(RoundedCornerShape(8.dp)).background(if (current) VColors.Gold else Color(0x18FFFFFF))
                    .clickable { vm.goToPly(i) }.padding(horizontal = 8.dp, vertical = 5.dp)) {
                    Text(p.san, color = if (current) Color(0xFF231800) else VColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun ControlBar(vm: GameViewModel, onResign: () -> Unit, onChat: () -> Unit, onAssist: (() -> Unit) -> Unit) {
    val over = vm.outcome != null
    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp).clip(RoundedCornerShape(20.dp))
        .background(Color(0x22FFFFFF)).padding(vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        CtrlButton(Icons.Filled.ChevronLeft, "Back") { vm.stepBack() }
        CtrlButton(Icons.Filled.ChevronRight, "Forward", enabled = vm.viewPly != null) { vm.stepForward() }
        if (vm.mode != GameMode.ONLINE) {
            CtrlButton(Icons.Filled.Lightbulb, "Hint", enabled = !over && vm.isMyTurn, tint = VColors.Gold) { onAssist { vm.requestHint() } }
            CtrlButton(Icons.AutoMirrored.Filled.Undo, "Undo", enabled = !over && vm.model.plies.isNotEmpty()) { onAssist { vm.takeBack() } }
        } else CtrlButton(Icons.AutoMirrored.Filled.Chat, "Chat", tint = VColors.Teal) { onChat() }
        CtrlButton(Icons.Filled.Handshake, "Draw", enabled = !over && vm.model.plies.size >= 2) { vm.offerDraw() }
        CtrlButton(Icons.Filled.Flag, "Resign", enabled = !over && vm.model.plies.isNotEmpty(), tint = VColors.Ember) { onResign() }
    }
}

@Composable
private fun CtrlButton(icon: ImageVector, label: String, enabled: Boolean = true, tint: Color = VColors.Text, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable(enabled = enabled) { onClick() }.padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, tint = if (enabled) tint else tint.copy(alpha = 0.3f))
        Text(label, fontSize = 10.sp, color = if (enabled) VColors.TextDim else VColors.TextDim.copy(alpha = 0.3f))
    }
}

@Composable
private fun ChatSheet(vm: GameViewModel, onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val quick = listOf("Good luck! 🍀", "Nice move! 👏", "Oops 😅", "Good game 🤝", "Rematch? 🔁")
    Box(Modifier.fillMaxSize().background(Color(0x88000000)).clickable { onClose() }, contentAlignment = Alignment.BottomCenter) {
        GlassCard(Modifier.fillMaxWidth().padding(10.dp).clickable(enabled = false) {}) {
            Column(Modifier.background(Color(0xEE15121C)).padding(14.dp)) {
                Text("Chat with ${if (vm.playerColor == PieceColor.WHITE) vm.blackName else vm.whiteName}", color = VColors.Text, fontWeight = FontWeight.Bold)
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 220.dp)) {
                    items(vm.chat) { c ->
                        Text("${if (c.fromMe) "You" else c.name}: ${c.text}", color = if (c.fromMe) VColors.Gold else VColors.Text,
                            modifier = Modifier.padding(vertical = 3.dp))
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(quick) { q -> Box(Modifier.clip(CircleShape).background(Color(0x22FFFFFF)).clickable { vm.sendChat(q) }.padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Text(q, color = VColors.Text, fontSize = 12.sp) } }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(text, { text = it.take(200) }, Modifier.weight(1f), singleLine = true, placeholder = { Text("Message") })
                    Spacer(Modifier.width(8.dp))
                    GlowButton("Send") { vm.sendChat(text); text = "" }
                }
            }
        }
    }
}

@Composable
private fun StatusLine(vm: GameViewModel) {
    vm.version
    val o = vm.outcome
    val text = when {
        o != null -> "${vm.resultTitle()} • ${o.reason.label}"
        vm.viewPly != null -> "Viewing move ${vm.viewPly!! + 1} — tap the board to return"
        vm.engineThinking && vm.mode == GameMode.ENGINE && !vm.isMyTurn -> "${vm.difficulty.emoji} ${vm.difficulty.title} is thinking…"
        vm.checkSquare != null -> "Check! ${if (vm.activeColor == PieceColor.WHITE) "White" else "Black"} must respond"
        vm.mode == GameMode.LOCAL || vm.isMyTurn -> "${if (vm.activeColor == PieceColor.WHITE) "White" else "Black"} to move"
        else -> "Waiting for opponent…"
    }
    Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0x1AFFFFFF)).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        PieceIcon(if (vm.activeColor == PieceColor.WHITE) "wP" else "bP", 20.dp)
        Spacer(Modifier.width(8.dp))
        Text(text, color = if (vm.checkSquare != null && o == null) VColors.Ember else VColors.Text, fontSize = 14.sp)
    }
}

/** Stockfish's verdict on the move that led to the position on screen, e.g. "12. Nf3  ★ Best  +0.4". */
@Composable
private fun MoveRatingChip(vm: GameViewModel) {
    vm.version
    val rating = vm.shownMoveRating
    val eval = vm.displayEval
    androidx.compose.animation.AnimatedContent(rating?.second?.uci to rating?.first, label = "rating") { _ ->
        Row(Modifier.clip(RoundedCornerShape(50)).background(Color(0x22FFFFFF)).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            if (rating != null) {
                val (cls, ply) = rating
                val idx = vm.model.plies.indexOf(ply)
                val num = "${idx / 2 + 1}${if (ply.moved.color == PieceColor.WHITE) "." else "..."}"
                Text("$num ${ply.san}", color = VColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(20.dp).clip(CircleShape).background(Color(cls.color)), contentAlignment = Alignment.Center) {
                    Text(cls.symbol, color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Black)
                }
                Spacer(Modifier.width(6.dp))
                Text(cls.label, color = Color(cls.color), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            } else {
                com.vchess.app.ui.components.ThinkingDots()
                Spacer(Modifier.width(8.dp))
                Text(if (vm.model.plies.isEmpty()) "Stockfish is evaluating…" else "Rating move…", color = VColors.TextDim, fontSize = 13.sp)
            }
            if (eval != null) {
                Spacer(Modifier.width(10.dp))
                Text(eval.display, color = VColors.Gold, fontWeight = FontWeight.Black, fontSize = 14.sp)
            }
        }
    }
}

/** Online connection status: our own reconnect, or the opponent having dropped. */
@Composable
private fun ConnectionBanner(vm: GameViewModel) {
    val connected by com.vchess.app.online.OnlineSession.connection.collectAsState()
    val text = when {
        !connected -> "Connection lost: reconnecting…"
        vm.opponentDisconnected -> "Opponent disconnected: waiting for them to reconnect…"
        else -> return
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp).clip(RoundedCornerShape(10.dp))
        .background(Color(0x55E58F2A)).padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        com.vchess.app.ui.components.ThinkingDots()
        Spacer(Modifier.width(8.dp))
        Text(text, color = VColors.Text, fontSize = 13.sp)
    }
}
