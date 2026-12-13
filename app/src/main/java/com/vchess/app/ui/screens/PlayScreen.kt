package com.vchess.app.ui.screens

import androidx.compose.ui.graphics.compositeOver
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.chess.ChessModel
import com.vchess.app.chess.GameFormat
import com.vchess.app.chess.START_FEN
import com.vchess.app.chess.TimeControl
import com.vchess.app.chess.sqIndex
import com.vchess.app.data.ActiveGame
import com.vchess.app.data.ActiveGameStore
import com.vchess.app.data.Prefs
import com.vchess.app.data.QuickConfig
import com.vchess.app.data.QuickPlay
import com.vchess.app.data.Ratings
import com.vchess.app.engine.Difficulty
import com.vchess.app.game.GameViewModel
import com.vchess.app.ui.board.BoardThemes
import com.vchess.app.ui.board.ChessBoard
import com.vchess.app.ui.board.PieceThemes
import com.vchess.app.ui.components.BotAvatar
import com.vchess.app.ui.components.BotPersonas
import com.vchess.app.ui.components.GlassCard
import com.vchess.app.ui.components.GlowButton
import com.vchess.app.ui.components.PieceIcon
import com.vchess.app.ui.components.PlayerAvatar
import com.vchess.app.ui.components.screenBackground
import com.vchess.app.ui.theme.VColors
import com.vchess.app.update.AppUpdater
import com.vchess.app.update.UpdateState
import io.github.alluhemanth.chess.core.piece.PieceColor
import kotlinx.coroutines.delay
import java.util.Calendar

private enum class SheetMode { ENGINE, LOCAL }

/** Starts a configured game (also used by Quick play). */
private fun launch(vm: GameViewModel, c: QuickConfig, fen: String = START_FEN) {
    QuickPlay.remember(c)
    if (c.mode == "ENGINE") {
        Prefs.update { it.copy(engineLevel = c.level) }
        val color = when (c.color) { "white" -> PieceColor.WHITE; "black" -> PieceColor.BLACK; else -> null }
        vm.startEngineGame(Difficulty.of(c.level), color, c.tc, fen)
    } else vm.startLocalGame(c.tc, fen)
}

@Composable
fun PlayScreen(vm: GameViewModel, go: (String) -> Unit, selectTab: (String) -> Unit, onStarted: () -> Unit, onResume: (ActiveGame) -> Unit) {
    val settings by Prefs.settings.collectAsState()
    val update by AppUpdater.state.collectAsState()
    val active by ActiveGameStore.current.collectAsState()
    val rated by Ratings.games.collectAsState()
    var sheet by remember { mutableStateOf<SheetMode?>(null) }
    val quick = remember(sheet, active) { QuickPlay.recent() }
    val greeting = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) { in 5..11 -> "Good morning"; in 12..17 -> "Good afternoon"; else -> "Good evening" }

    Column(Modifier.fillMaxSize().screenBackground().statusBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.clickable { selectTab("profile") }) { PlayerAvatar(44.dp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(greeting, color = VColors.TextDim, fontSize = 13.sp)
                Text(settings.playerName, style = MaterialTheme.typography.titleLarge, color = VColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (update is UpdateState.Available || update is UpdateState.ReadyToInstall || update is UpdateState.Downloading)
                IconButton(onClick = { go("settings") }) { Icon(Icons.Filled.SystemUpdate, "Update available", tint = VColors.Accent) }
            IconButton(onClick = { go("settings") }) { Icon(Icons.Filled.Settings, "Settings", tint = VColors.TextDim) }
        }

        com.vchess.app.ui.components.EngineDownloadBanner(Modifier.padding(bottom = 8.dp))
        active?.takeIf { it.moves.isNotEmpty() }?.let { g ->
            Spacer(Modifier.height(4.dp)); ResumeCard(g) { onResume(g) }
        }

        if (quick.isNotEmpty()) {
            SectionLabel("Quick play")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(quick) { c -> QuickChip(c) { launch(vm, c); onStarted() } }
            }
        }

        SectionLabel("Play")
        GlassCard(Modifier.fillMaxWidth(), onClick = { sheet = SheetMode.ENGINE }) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(92.dp).height(52.dp)) {
                    BotAvatar(3, 48.dp, Modifier.offset(x = 0.dp), showLevel = false)
                    BotAvatar(6, 48.dp, Modifier.offset(x = 22.dp), showLevel = false)
                    BotAvatar(10, 48.dp, Modifier.offset(x = 44.dp), showLevel = false)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Play vs Computer", style = MaterialTheme.typography.titleMedium, color = VColors.Text)
                    Text("10 bots · Stockfish 17.1 · rated", color = VColors.TextDim, fontSize = 13.sp)
                }
                Text("›", color = VColors.TextDim, fontSize = 26.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ModeTile("Play Online", "Rooms & codes", "wN", Modifier.weight(1f), 1) { go("online") }
            ModeTile("Pass & Play", "Same device", "wK", Modifier.weight(1f), 2) { sheet = SheetMode.LOCAL }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val pr by Prefs.stats.collectAsState()
            ModeTile("Puzzles", "Rating ${pr.puzzleRating}", "bN", Modifier.weight(1f), 3) { selectTab("puzzles") }
            ModeTile("Review games", "AI analysis", "wB", Modifier.weight(1f), 4) { go("history") }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ModeTile("Import games", "Lichess · Chess.com", "bQ", Modifier.weight(1f), 5) { go("import") }
            ModeTile("Board editor", "Set up any position", "wR", Modifier.weight(1f), 0) { go("editor") }
        }

        // Ratings summary
        SectionLabel("Your ratings")
        GlassCard(Modifier.fillMaxWidth(), onClick = { selectTab("stats") }) {
            val latest = rated.groupBy { it.level to it.format }.values.map { it.last() }
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(latest.maxOfOrNull { it.ratingAfter }?.toString() ?: "${Ratings.START}", color = VColors.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text(latest.maxByOrNull { it.ratingAfter }?.let { "Best · ${BotPersonas.of(it.level).name} · ${it.gameFormat.title}" } ?: "Play a rated game to get started",
                        color = VColors.TextDim, fontSize = 12.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("${rated.size} rated games", color = VColors.Text, fontSize = 13.sp)
                    if (rated.isNotEmpty()) Text("${rated.count { it.isWin } * 100 / rated.size}% wins", color = VColors.Good, fontSize = 13.sp)
                }
            }
        }

        SectionLabel("Game of the day")
        GameOfTheDay(settings.boardTheme, settings.pieceTheme)
        Spacer(Modifier.height(24.dp))
    }

    // A position handed over by the board editor or "play from here" opens the setup sheet with it.
    val pending = com.vchess.app.data.PendingSetup.fen
    LaunchedEffect(pending) { if (pending != null) sheet = SheetMode.ENGINE }
    sheet?.let { mode ->
        val p = com.vchess.app.data.PendingSetup
        SetupSheet(mode, onDismiss = { sheet = null; p.clear() }, initialFen = p.fen, initialColor = p.color, subtitle = p.title) { c, fen ->
            sheet = null; p.clear(); launch(vm, c, fen); onStarted()
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = VColors.Text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 20.dp, bottom = 10.dp))
}

@Composable
private fun ModeTile(title: String, subtitle: String, piece: String, modifier: Modifier, tint: Int = 0, onClick: () -> Unit) {
    GlassCard(modifier.height(104.dp), onClick = onClick) {
        Column(Modifier.fillMaxSize().padding(14.dp)) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(if (VColors.colorful) VColors.tint(tint).copy(alpha = 0.85f) else VColors.SurfaceHi), contentAlignment = Alignment.Center) {
                PieceIcon(piece, 28.dp)
            }
            Spacer(Modifier.weight(1f))
            Text(title, color = VColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(subtitle, color = VColors.TextDim, fontSize = 12.sp, maxLines = 1)
        }
    }
}

@Composable
private fun QuickChip(c: QuickConfig, onClick: () -> Unit) {
    GlassCard(onClick = onClick, shape = RoundedCornerShape(14.dp)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (c.mode == "ENGINE") BotAvatar(c.level, 30.dp, showLevel = false) else PieceIcon("wK", 30.dp)
            Spacer(Modifier.width(8.dp))
            Column {
                Text(if (c.mode == "ENGINE") BotPersonas.of(c.level).name else "Pass & Play", color = VColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text("${c.tc.format.title} ${c.tc.label}", color = VColors.TextDim, fontSize = 11.sp)
            }
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(26.dp).clip(CircleShape).background(VColors.Accent), contentAlignment = Alignment.Center) {
                Text("▶", color = VColors.OnAccent, fontSize = 11.sp)
            }
        }
    }
}

/** Unfinished game saved on this device: resume it or discard it. */
@Composable
fun ResumeCard(g: ActiveGame, onResume: () -> Unit) {
    val title = when (g.mode) {
        "ENGINE" -> "vs ${BotPersonas.of(g.level).name} · ${Difficulty.of(g.level).title}"
        "ONLINE" -> "Online vs ${g.online?.opponent ?: "opponent"}"
        else -> "Pass & Play"
    }
    GlassCard(Modifier.fillMaxWidth(), onClick = onResume, glow = androidx.compose.ui.graphics.SolidColor(VColors.Accent)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (g.mode == "ENGINE") BotAvatar(g.level, 40.dp, showLevel = false)
            else Box(Modifier.size(40.dp).clip(CircleShape).background(VColors.AccentSoft), contentAlignment = Alignment.Center) { Text("▶", color = VColors.Accent) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Resume game", style = MaterialTheme.typography.titleMedium, color = VColors.Text)
                Text("$title · ${g.tc.label} · move ${(g.moves.size + 1) / 2}", color = VColors.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = {
                if (g.mode == "ONLINE") com.vchess.app.online.OnlineSession.leave()
                ActiveGameStore.clear()
            }) { Text("Discard", color = VColors.TextDim) }
        }
    }
}

/** Morphy's "Opera Game" (1858), auto-played on a small board. */
private val OPERA = listOf("e2e4", "e7e5", "g1f3", "d7d6", "d2d4", "c8g4", "d4e5", "g4f3", "d1f3", "d6e5", "f1c4", "g8f6",
    "f3b3", "d8e7", "b1c3", "c7c6", "c1g5", "b7b5", "c3b5", "c6b5", "c4b5", "b8d7", "e1c1", "a8d8", "d1d7", "d8d7", "h1d1",
    "e7e6", "b5d7", "f6d7", "b3b8", "d7b8", "d1d8")

@Composable
private fun GameOfTheDay(boardTheme: String, pieceTheme: String) {
    val model = remember { ChessModel() }
    var v by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1600)
            if (model.plies.size >= OPERA.size) { delay(2500); while (model.undo() != null) {} } else model.play(OPERA[model.plies.size])
            v++
        }
    }
    GlassCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(150.dp)) {
                v
                val last = model.lastPly
                ChessBoard(model.pieces(), boardTheme = BoardThemes.of(boardTheme), pieceTheme = PieceThemes.of(pieceTheme),
                    lastMove = last?.let { sqIndex(it.move.from) to sqIndex(it.move.to) }, showCoords = false, animMs = 380,
                    interactive = false, framed = false)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("The Opera Game", color = VColors.Text, fontWeight = FontWeight.SemiBold)
                Text("Paul Morphy vs Duke Karl & Count Isouard, Paris 1858", color = VColors.TextDim, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                v
                Text(model.lastPly?.let { "${(model.plies.size + 1) / 2}. ${it.san}" } ?: "Starting position", color = VColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SetupSheet(mode: SheetMode, onDismiss: () -> Unit, initialFen: String? = null, initialColor: String = "random",
                       subtitle: String? = null, onStart: (QuickConfig, String) -> Unit) {
    val settings by Prefs.settings.collectAsState()
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var level by remember { mutableIntStateOf(settings.engineLevel.coerceIn(1, 10)) }
    var format by remember { mutableStateOf(if (mode == SheetMode.ENGINE) GameFormat.RAPID else GameFormat.BLITZ) }
    var tc by remember { mutableStateOf(TimeControl.presets[format]!!.let { it[it.size / 2] }) }
    var color by remember { mutableStateOf(initialColor) }
    var showFen by remember { mutableStateOf(initialFen != null) }
    var fen by remember { mutableStateOf(initialFen ?: "") }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = VColors.Surface.compositeOver(VColors.Bg)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding()) {
            Text(if (mode == SheetMode.ENGINE) "Play vs Computer" else "Pass & Play", style = MaterialTheme.typography.titleLarge, color = VColors.Text)
            subtitle?.let { Text(it, color = VColors.TextDim, fontSize = 13.sp) }
            if (initialFen != null) Text("Starts from your position · unrated", color = VColors.Accent, fontSize = 12.sp)
            Spacer(Modifier.height(14.dp))

            if (mode == SheetMode.ENGINE) {
                val p = BotPersonas.of(level); val d = Difficulty.of(level)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BotAvatar(level, 64.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = VColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("${d.title} · ~${d.elo} Elo", color = VColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(p.tagline, color = VColors.TextDim, fontSize = 13.sp)
                    }
                }
                Slider(level.toFloat(), { level = it.toInt().coerceIn(1, 10) }, valueRange = 1f..10f, steps = 8,
                    colors = SliderDefaults.colors(thumbColor = VColors.Accent, activeTrackColor = VColors.Accent, inactiveTrackColor = VColors.SurfaceHi))
                Row { Text("Easier", color = VColors.TextDim, fontSize = 11.sp); Spacer(Modifier.weight(1f)); Text("Level $level of 10", color = VColors.TextDim, fontSize = 11.sp); Spacer(Modifier.weight(1f)); Text("Harder", color = VColors.TextDim, fontSize = 11.sp) }
                Spacer(Modifier.height(10.dp))
                val my = Ratings.rating(level, tc.format); val n = Ratings.gamesIn(level, tc.format)
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(VColors.AccentSoft).padding(10.dp)) {
                    Text("Your ${tc.format.title} rating vs ${p.name}: $my" + if (n == 0) " (new)" else " · $n games", color = VColors.Text, fontSize = 13.sp)
                }
            }

            Text("Time control", color = VColors.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(VColors.SurfaceHi).padding(3.dp)) {
                GameFormat.entries.forEach { f ->
                    val sel = f == format
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (sel) VColors.Surface else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { format = f; tc = TimeControl.presets[f]!!.let { it[it.size / 2] } }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                        Text(if (f == GameFormat.UNLIMITED) "Casual" else f.title, color = if (sel) VColors.Text else VColors.TextDim, fontSize = 12.sp, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeControl.presets[format]!!.forEach { t -> Chip(t.label, t == tc, sub = if (t.isUnlimited) "no clock" else if (t.incrementSeconds > 0) "+${t.incrementSeconds}s/move" else "no increment") { tc = t } }
            }

            if (mode == SheetMode.ENGINE) {
                Text("Play as", color = VColors.TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("white" to "wK", "random" to "", "black" to "bK").forEach { (id, code) ->
                        val sel = color == id
                        Row(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (sel) VColors.AccentSoft else VColors.SurfaceHi)
                            .border(1.5.dp, if (sel) VColors.Accent else VColors.Outline, RoundedCornerShape(10.dp)).clickable { color = id }
                            .padding(vertical = 10.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                            if (code.isNotEmpty()) PieceIcon(code, 22.dp) else Text("?", color = VColors.Text, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.width(6.dp))
                            Text(id.replaceFirstChar { it.uppercase() }, color = VColors.Text, fontSize = 13.sp)
                        }
                    }
                }
                TextButton(onClick = { showFen = !showFen }, modifier = Modifier.padding(top = 4.dp)) {
                    Text(if (showFen) "Hide custom position" else "Start from a custom position (FEN)…", color = VColors.Accent, fontSize = 13.sp)
                }
                AnimatedVisibility(showFen) {
                    OutlinedTextField(fen, { fen = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("Paste a FEN") },
                        isError = fen.isNotBlank() && !ChessModel.isValidFen(fen.trim()))
                }
            }
            Spacer(Modifier.height(16.dp))
            GlowButton("Start game", Modifier.fillMaxWidth()) {
                val start = fen.trim().takeIf { it.isNotBlank() && ChessModel.isValidFen(it) } ?: START_FEN
                onStart(QuickConfig(mode.name, level, tc, color), start)
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
