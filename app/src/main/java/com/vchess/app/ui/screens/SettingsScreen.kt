package com.vchess.app.ui.screens

import androidx.activity.result.contract.ActivityResultContracts

import androidx.activity.compose.rememberLauncherForActivityResult

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.chess.ChessModel
import com.vchess.app.data.Prefs
import com.vchess.app.engine.StockfishBridge
import com.vchess.app.ui.board.BoardThemes
import com.vchess.app.ui.board.ChessBoard
import com.vchess.app.ui.board.PieceThemes
import com.vchess.app.ui.components.GlassCard
import com.vchess.app.ui.components.GlowButton
import com.vchess.app.ui.components.PieceIcon
import com.vchess.app.ui.theme.VColors
import com.vchess.app.update.AppUpdater
import com.vchess.app.update.UpdateState
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val s by Prefs.settings.collectAsState()
    val update by AppUpdater.state.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showKey by remember { mutableStateOf(false) }
    val preview = remember { ChessModel("r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3").pieces() }

    ScreenScaffold("Settings", onBack) {
        SectionTitle("App updates")
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("V-Chess ${AppUpdater.currentVersion}", color = VColors.Text, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                when (val u = update) {
                    UpdateState.Idle -> Text("Updates are downloaded from GitHub Releases and installed in-app.", color = VColors.TextDim, fontSize = 13.sp)
                    UpdateState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)); Text("Checking…", color = VColors.Text)
                    }
                    UpdateState.UpToDate -> Text("✓ You have the latest version.", color = VColors.Good)
                    is UpdateState.Available -> {
                        Text("New version ${u.info.version} available!", color = VColors.Teal, fontWeight = FontWeight.Bold)
                        if (u.info.notes.isNotBlank()) Text(u.info.notes.take(600), color = VColors.TextDim, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
                        if (u.info.sizeBytes > 0) Text("%.1f MB".format(u.info.sizeBytes / 1_048_576.0), color = VColors.TextDim, fontSize = 12.sp)
                        Spacer(Modifier.height(8.dp))
                        GlowButton("Download update", Modifier.fillMaxWidth()) { scope.launch { AppUpdater.download(context, u.info) } }
                    }
                    is UpdateState.Downloading -> {
                        Text("Downloading ${u.info.version}… ${(u.progress * 100).toInt()}%", color = VColors.Text)
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(progress = { u.progress }, Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), color = VColors.Teal)
                    }
                    is UpdateState.ReadyToInstall -> {
                        Text("Version ${u.info.version} is ready to install.", color = VColors.Good)
                        Spacer(Modifier.height(8.dp))
                        GlowButton("Install now", Modifier.fillMaxWidth()) {
                            if (AppUpdater.canInstall(context)) AppUpdater.install(context, u.file) else AppUpdater.requestInstallPermission(context)
                        }
                        if (!AppUpdater.canInstall(context)) Text("Allow \"Install unknown apps\" for V-Chess, then tap Install again.", color = VColors.TextDim, fontSize = 12.sp)
                    }
                    is UpdateState.Failed -> Text("Update check failed: ${u.message}", color = VColors.Bad, fontSize = 13.sp)
                }
                Spacer(Modifier.height(10.dp))
                if (update !is UpdateState.Downloading) GlowButton("Check for updates", Modifier.fillMaxWidth()) { scope.launch { AppUpdater.check() } }
                ToggleRow("Check automatically on launch", s.autoUpdateCheck) { v -> Prefs.update { it.copy(autoUpdateCheck = v) } }
            }
        }

        SectionTitle("Appearance")
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(VColors.SurfaceHi).padding(3.dp)) {
            listOf("system" to "System", "light" to "Light", "dark" to "Dark", "colorful" to "Colorful").forEach { (id, label) ->
                val sel = s.themeMode == id
                Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (sel) VColors.Surface else Color.Transparent)
                    .clickable { Prefs.update { it.copy(themeMode = id) } }.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                    Text(label, color = if (sel) VColors.Text else VColors.TextDim, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }

        SectionTitle("Player")
        OutlinedTextField(s.playerName, { v -> Prefs.update { it.copy(playerName = v.take(20)) } }, Modifier.fillMaxWidth(), label = { Text("Display name") }, singleLine = true)

        SectionTitle("Board")
        ChessBoard(preview, Modifier.fillMaxWidth(0.6f).align(Alignment.CenterHorizontally), boardTheme = BoardThemes.of(s.boardTheme),
            pieceTheme = PieceThemes.of(s.pieceTheme), showCoords = s.showCoords, lastMove = 6 to 21, interactive = false)
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(BoardThemes.all) { t ->
                Column(Modifier.clip(RoundedCornerShape(12.dp)).clickable { Prefs.update { it.copy(boardTheme = t.id) } }.padding(4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp))
                        .border(3.dp, if (s.boardTheme == t.id) VColors.Gold else Color.Transparent, RoundedCornerShape(10.dp))) {
                        Column { repeat(2) { r -> Row { repeat(2) { f -> Box(Modifier.size(32.dp).background(if ((r + f) % 2 == 0) t.light else t.dark)) } } } }
                    }
                    Text(t.name, color = if (s.boardTheme == t.id) VColors.Gold else VColors.TextDim, fontSize = 10.sp)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(PieceThemes.all) { t ->
                Column(Modifier.clip(RoundedCornerShape(12.dp)).background(if (s.pieceTheme == t.id) VColors.AccentSoft else VColors.SurfaceHi)
                    .clickable { Prefs.update { it.copy(pieceTheme = t.id) } }.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row { PieceIcon("wQ", 34.dp, themeId = t.id); PieceIcon("bN", 34.dp, themeId = t.id) }
                    Text(t.name, color = VColors.TextDim, fontSize = 10.sp)
                }
            }
        }
        ToggleRow("Show coordinates", s.showCoords) { v -> Prefs.update { it.copy(showCoords = v) } }
        ToggleRow("Show legal moves", s.showLegal) { v -> Prefs.update { it.copy(showLegal = v) } }
        ToggleRow("Highlight last move", s.showLastMove) { v -> Prefs.update { it.copy(showLastMove = v) } }
        ToggleRow("Always promote to queen", s.autoQueen) { v -> Prefs.update { it.copy(autoQueen = v) } }
        ToggleRow("Pre-moves (queue a move on the opponent's turn)", s.premoves) { v -> Prefs.update { it.copy(premoves = v) } }
        ToggleRow("Confirm moves before playing", s.confirmMoves) { v -> Prefs.update { it.copy(confirmMoves = v) } }
        Text("Long-press a square to highlight it; long-press and drag to draw an arrow.", color = VColors.TextDim, fontSize = 12.sp)
        Text("Animation speed: ${"%.1f".format(s.animSpeed)}×", color = VColors.Text, modifier = Modifier.padding(top = 8.dp))
        Slider(s.animSpeed, { v -> Prefs.update { it.copy(animSpeed = v) } }, valueRange = 0.5f..2f)

        SectionTitle("Accessibility")
        Text("Text size", color = VColors.Text)
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(10.dp)).background(VColors.SurfaceHi).padding(3.dp)) {
            listOf(1f to "Default", 1.15f to "Large", 1.3f to "Largest").forEach { (v, label) ->
                val sel = kotlin.math.abs(s.textScale - v) < 0.01f
                Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (sel) VColors.Surface else Color.Transparent)
                    .clickable { Prefs.update { it.copy(textScale = v) } }.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                    Text(label, color = if (sel) VColors.Text else VColors.TextDim, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }
        ToggleRow("High-contrast board and pieces", s.highContrast) { v ->
            Prefs.update { if (v) it.copy(highContrast = true, boardTheme = "contrast", pieceTheme = "flat") else it.copy(highContrast = false, boardTheme = "walnut", pieceTheme = "chessnut") }
        }
        Text("With TalkBack on, each square is read out (\"e4, white knight\"); double-tap to select a piece, then double-tap a target square.",
            color = VColors.TextDim, fontSize = 12.sp)

        SectionTitle("Backup & restore")
        BackupSettings()

        SectionTitle("Sound & feel")
        ToggleRow("Sound effects", s.sound) { v -> Prefs.update { it.copy(sound = v) } }
        ToggleRow("Haptic feedback", s.haptics) { v -> Prefs.update { it.copy(haptics = v) } }

        SectionTitle("Daily puzzle reminder")
        DailyReminderSettings()

        SectionTitle("Engine & analysis")
        Text(when {
            !StockfishBridge.available -> "Engine: V-Chess Lite (native Stockfish unavailable)"
            com.vchess.app.engine.EngineNets.isReady -> "Engine: Stockfish 17.1 NNUE (native)"
            else -> "Engine: V-Chess Lite until Stockfish finishes downloading"
        }, color = VColors.TextDim, fontSize = 13.sp)
        com.vchess.app.ui.components.EngineDownloadBanner(Modifier.padding(top = 8.dp), showWhenReady = false)
        Text("Review depth: ${s.analysisDepth}", color = VColors.Text, modifier = Modifier.padding(top = 8.dp))
        Slider(s.analysisDepth.toFloat(), { v -> Prefs.update { it.copy(analysisDepth = v.toInt()) } }, valueRange = 8f..22f, steps = 13)

        SectionTitle("AI Coach (Claude)")
        Text("Add your Anthropic API key to get in-depth coaching reviews written by Claude. The key is stored only on this device.",
            color = VColors.TextDim, fontSize = 13.sp)
        OutlinedTextField(s.claudeApiKey, { v -> Prefs.update { it.copy(claudeApiKey = v.trim()) } }, Modifier.fillMaxWidth(),
            label = { Text("Claude API key") }, singleLine = true,
            visualTransformation = if (showKey) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = { Text(if (showKey) "Hide" else "Show", color = VColors.Gold, modifier = Modifier.clickable { showKey = !showKey }.padding(8.dp)) })

        SectionTitle("Multiplayer server")
        OutlinedTextField(s.brokerUrl, { v -> Prefs.update { it.copy(brokerUrl = v.trim()) } }, Modifier.fillMaxWidth(),
            label = { Text("Custom MQTT WebSocket URL (optional)") }, placeholder = { Text("wss://broker.example.com:8084/mqtt") }, singleLine = true)
        Text("Leave empty to use the built-in public relays. Both players must use the same server.", color = VColors.TextDim, fontSize = 12.sp)

        SectionTitle("Credits")
        Text("""• Chess rules: chess-core-kmp by alluhemanth (MIT)
• Engine: Stockfish 17.1 (GPL-3.0) via the JNI bridge from BenjyRead/JNI-Stockfish (GPL-3.0)
• Pieces: Cburnett (GPLv2+), Chessnut by Alexis Luengas (Apache 2.0), Merida by Armando Hernandez Marroquin (GPLv2+), Fantasy by Maurizio Monge (MIT); SVG rendering by AndroidSVG (Apache 2.0)
• Opening names & explorer lines: Lichess chess-openings (CC0)
• Najdorf, Evans Gambit & London System descriptions: Atlas Chess, Chess-Openings-Database-Explained (MIT)
• Other opening guides: written for V-Chess
• Puzzles: Lichess open database (CC0)
• AI coaching: Claude by Anthropic""", color = VColors.TextDim, fontSize = 12.sp)
        BottomSpacer()
    }
}

@Composable
private fun BackupSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            msg = runCatching { com.vchess.app.data.Backup.exportTo(context, uri) }
                .fold({ "Backup saved." to true }, { "Couldn't save the backup: ${it.message}" to false })
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            msg = runCatching { com.vchess.app.data.Backup.importFrom(context, uri) }
                .fold({ "Restored: ${it.games} new game(s), ${it.ratedGames} rated games, ${it.settings} settings." to true },
                    { "Couldn't restore: ${it.message}" to false })
        }
    }
    Text("Save your games, ratings, puzzle and opening progress, repertoire, streaks and settings to a file — e.g. before switching phones. Your Claude API key is not included.",
        color = VColors.TextDim, fontSize = 13.sp)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GlowButton("Back up", Modifier.weight(1f), brush = VColors.tealBrush) {
            val date = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
            save.launch("v-chess-backup-$date.json")
        }
        GlowButton("Restore", Modifier.weight(1f), brush = VColors.neutralBrush) { open.launch(arrayOf("application/json", "text/*", "*/*")) }
    }
    msg?.let { (t, ok) -> Text(t, color = if (ok) VColors.Good else VColors.Bad, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp)) }
}

@Composable
private fun DailyReminderSettings() {
    val context = LocalContext.current
    val daily = com.vchess.app.data.Daily
    var denied by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        denied = !ok
        daily.setReminder(ok); com.vchess.app.daily.Reminders.schedule(context)
    }
    Text("🔥 Day streak: ${daily.currentStreak} (best ${daily.bestStreak}). Solve a puzzle, finish a game or a drill each day to keep it.",
        color = VColors.TextDim, fontSize = 13.sp)
    ToggleRow("Remind me to solve the daily puzzle", daily.reminder) { on ->
        if (on && android.os.Build.VERSION.SDK_INT >= 33 && !com.vchess.app.daily.Reminders.canNotify(context)) {
            permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        } else { daily.setReminder(on); com.vchess.app.daily.Reminders.schedule(context) }
    }
    if (daily.reminder) {
        Text("Reminder time: %02d:00".format(daily.reminderHour), color = VColors.Text)
        Slider(daily.reminderHour.toFloat(), { v -> daily.setReminder(true, v.toInt()) }, valueRange = 6f..23f, steps = 16,
            onValueChangeFinished = { com.vchess.app.daily.Reminders.schedule(context) })
        Text("Skipped on days you have already played.", color = VColors.TextDim, fontSize = 12.sp)
    }
    if (denied) Text("Notifications are blocked for V-Chess. Allow them in system settings to get reminders.", color = VColors.Bad, fontSize = 12.sp)
    Text("Tip: add the V-Chess widget to your home screen to see the puzzle of the day.", color = VColors.TextDim, fontSize = 12.sp)
}

@Composable
private fun ToggleRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = VColors.Text, modifier = Modifier.weight(1f))
        Switch(value, onChange)
    }
}
