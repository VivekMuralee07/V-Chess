package com.vchess.app.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.chess.ChessModel
import com.vchess.app.chess.START_FEN
import com.vchess.app.chess.TimeControl
import com.vchess.app.data.Prefs
import com.vchess.app.engine.Difficulty
import com.vchess.app.engine.StockfishBridge
import com.vchess.app.game.GameViewModel
import com.vchess.app.ui.components.GlassCard
import com.vchess.app.ui.components.GlowButton
import com.vchess.app.ui.theme.VColors
import io.github.alluhemanth.chess.core.piece.PieceColor

@Composable
fun EngineSetupScreen(vm: GameViewModel, onBack: () -> Unit, onStart: () -> Unit) {
    val settings by Prefs.settings.collectAsState()
    var level by remember { mutableStateOf(Difficulty.of(settings.engineLevel)) }
    var color by remember { mutableStateOf("white") }
    var tc by remember { mutableStateOf(TimeControl(600, 5)) }
    var fen by remember { mutableStateOf("") }
    ScreenScaffold("Play vs Computer", onBack) {
        GlassCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(level.emoji, fontSize = 44.sp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(level.title, style = MaterialTheme.typography.titleLarge, color = VColors.Text)
                    Text("Level ${level.level} • ~${level.elo} Elo", color = VColors.Gold)
                    val myRating = com.vchess.app.data.Ratings.rating(level.level, tc.format)
                    val myGames = com.vchess.app.data.Ratings.gamesIn(level.level, tc.format)
                    Text("Your ${tc.format.title} rating here: $myRating" + if (myGames == 0) " (new)" else " ($myGames games)",
                        color = VColors.Teal, fontSize = 12.sp)
                    Text(if (StockfishBridge.available) "Powered by Stockfish 17.1 (NNUE)" else "Lite engine (Stockfish unavailable on this device)",
                        color = VColors.TextDim, fontSize = 11.sp)
                }
            }
        }
        SectionTitle("Difficulty")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Difficulty.entries.chunked(5).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { d ->
                        val sel = d == level
                        Box(Modifier.weight(1f).height(64.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (sel) Brush.verticalGradient(listOf(VColors.GoldLight, VColors.GoldDeep))
                                else Brush.verticalGradient(listOf(Color(0x26FFFFFF), Color(0x10FFFFFF))))
                            .border(1.dp, if (sel) VColors.GoldLight else Color(0x22FFFFFF), RoundedCornerShape(14.dp))
                            .clickable { level = d }, contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(d.emoji, fontSize = 20.sp)
                                Text("${d.level}", color = if (sel) Color(0xFF241800) else VColors.Text, fontWeight = FontWeight.Black)
                            }
                        }
                    }
                }
            }
        }
        SectionTitle("Play as")
        ColorPicker(color) { color = it }
        SectionTitle("Time control")
        TimeControlPicker(tc, { tc = it })
        SectionTitle("Custom start position (optional FEN)")
        OutlinedTextField(fen, { fen = it }, Modifier.fillMaxWidth(), placeholder = { Text("Leave empty for the standard position") },
            singleLine = true, isError = fen.isNotBlank() && !ChessModel.isValidFen(fen.trim()))
        Spacer(Modifier.height(20.dp))
        GlowButton("Start Game", Modifier.fillMaxWidth()) {
            Prefs.update { it.copy(engineLevel = level.level) }
            val c = when (color) { "white" -> PieceColor.WHITE; "black" -> PieceColor.BLACK; else -> null }
            val start = fen.trim().takeIf { it.isNotBlank() && ChessModel.isValidFen(it) } ?: START_FEN
            vm.startEngineGame(level, c, tc, start)
            onStart()
        }
        BottomSpacer()
    }
}

@Composable
fun LocalSetupScreen(vm: GameViewModel, onBack: () -> Unit, onStart: () -> Unit) {
    var tc by remember { mutableStateOf(TimeControl(300, 3)) }
    ScreenScaffold("Pass & Play", onBack) {
        Text("Two players on one device. The board can be flipped at any time.", color = VColors.TextDim)
        SectionTitle("Time control")
        TimeControlPicker(tc, { tc = it })
        Spacer(Modifier.height(24.dp))
        GlowButton("Start Game", Modifier.fillMaxWidth()) { vm.startLocalGame(tc); onStart() }
        BottomSpacer()
    }
}

@Composable
fun Dot(color: Color) = Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(color))
