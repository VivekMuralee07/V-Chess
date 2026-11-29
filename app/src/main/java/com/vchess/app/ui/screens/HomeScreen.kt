package com.vchess.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.chess.ChessModel
import com.vchess.app.chess.sqIndex
import com.vchess.app.data.Prefs
import com.vchess.app.ui.board.BoardThemes
import com.vchess.app.ui.board.ChessBoard
import com.vchess.app.ui.board.PieceThemes
import com.vchess.app.ui.components.AnimatedBackground
import com.vchess.app.ui.components.GlassCard
import com.vchess.app.ui.components.PieceIcon
import com.vchess.app.ui.components.ShimmerText
import com.vchess.app.ui.theme.VColors
import com.vchess.app.update.AppUpdater
import com.vchess.app.update.UpdateState
import kotlinx.coroutines.delay
import kotlin.math.sin

/** Morphy's "Opera Game" (1858), looped on the hero board. */
private val OPERA_GAME = listOf("e2e4", "e7e5", "g1f3", "d7d6", "d2d4", "c8g4", "d4e5", "g4f3", "d1f3", "d6e5", "f1c4", "g8f6",
    "f3b3", "d8e7", "b1c3", "c7c6", "c1g5", "b7b5", "c3b5", "c6b5", "c4b5", "b8d7", "e1c1", "a8d8", "d1d7", "d8d7", "h1d1",
    "e7e6", "b5d7", "f6d7", "b3b8", "d7b8", "d1d8")

@Composable
fun HomeScreen(nav: (String) -> Unit, onResume: (com.vchess.app.data.ActiveGame) -> Unit = {}) {
    val settings by Prefs.settings.collectAsState()
    val stats by Prefs.stats.collectAsState()
    val update by AppUpdater.state.collectAsState()
    val active by com.vchess.app.data.ActiveGameStore.current.collectAsState()
    // Entrance animation only on first launch, not every time you come back to home.
    var shown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }

    // Hero board auto-play
    val hero = remember { ChessModel() }
    var heroVersion by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1400)
            if (hero.plies.size >= OPERA_GAME.size) { delay(2500); while (hero.undo() != null) {}; }
            else hero.play(OPERA_GAME[hero.plies.size])
            heroVersion++
        }
    }
    val inf = rememberInfiniteTransition(label = "home")
    val phase by inf.animateFloat(0f, 6.2832f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "ph")

    AnimatedBackground {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { nav("tutorial") }, modifier = Modifier.clip(CircleShape).background(Color(0x22FFFFFF))) {
                    Icon(Icons.Filled.Info, "How to play", tint = VColors.Gold)
                }
                Spacer(Modifier.weight(1f))
                if (update is UpdateState.Available || update is UpdateState.ReadyToInstall || update is UpdateState.Downloading) {
                    IconButton(onClick = { nav("settings") }, modifier = Modifier.clip(CircleShape).background(VColors.Teal.copy(alpha = 0.25f))) {
                        Icon(Icons.Filled.SystemUpdate, "Update available", tint = VColors.Teal)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                IconButton(onClick = { nav("settings") }, modifier = Modifier.clip(CircleShape).background(Color(0x22FFFFFF))) {
                    Icon(Icons.Filled.Settings, "Settings", tint = VColors.Text)
                }
            }
            Spacer(Modifier.height(4.dp))
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                ShimmerText("V-CHESS", MaterialTheme.typography.displayLarge)
                Text("PLAY  •  LEARN  •  CONQUER", color = VColors.TextDim, letterSpacing = 4.sp, fontSize = 11.sp)
            }
            Spacer(Modifier.height(16.dp))
            // Static 3D tilt + gentle 2D float: re-projecting a large shadowed layer in 3D every frame
            // was expensive enough on mid-range phones to delay touch handling.
            Box(Modifier.fillMaxWidth().padding(horizontal = 56.dp).graphicsLayer {
                rotationX = 12f; cameraDistance = 18f * density
                translationY = sin(phase) * 6f
            }) {
                heroVersion
                val last = hero.lastPly
                ChessBoard(
                    pieces = hero.pieces(),
                    boardTheme = BoardThemes.of(settings.boardTheme), pieceTheme = PieceThemes.of(settings.pieceTheme),
                    lastMove = last?.let { sqIndex(it.move.from) to sqIndex(it.move.to) },
                    checkSquare = if (last?.isCheck == true) hero.kingIndex(hero.sideToMove) else null,
                    showCoords = false, animMs = 420, interactive = false,
                )
            }
            Text("Morphy vs. Duke & Count — Paris Opera, 1858", color = VColors.TextDim, fontSize = 11.sp,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(18.dp))

            AnimatedVisibility(shown, enter = fadeIn(tween(600)) + slideInVertically(tween(600)) { it / 3 }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    active?.takeIf { it.moves.isNotEmpty() }?.let { g -> ResumeCard(g, onResume = { onResume(g) }) }
                    BigMenuCard("Play vs Computer", "Stockfish 17.1 • 10 levels from Novice to Max", "bQ",
                        Brush.linearGradient(listOf(Color(0xFFE9B949), Color(0xFFB0641E)))) { nav("engineSetup") }
                    BigMenuCard("Play Online", "Public rooms • Join with a 6-letter code", "wN",
                        Brush.linearGradient(listOf(Color(0xFF2EE6C5), Color(0xFF1E6FA8)))) { nav("online") }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SmallMenuCard("Pass & Play", "Same device", "wK", Modifier.weight(1f)) { nav("localSetup") }
                        SmallMenuCard("Puzzles", "Rating ${stats.puzzleRating}", "bN", Modifier.weight(1f)) { nav("puzzles") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SmallMenuCard("Review & Analyze", "AI game review", "wB", Modifier.weight(1f)) { nav("history") }
                        SmallMenuCard("Learn the Rules", "Illustrated guide", "bR", Modifier.weight(1f)) { nav("tutorial") }
                    }
                    GlassCard(Modifier.fillMaxWidth(), onClick = { nav("stats") }) {
                      Column(Modifier.padding(top = 4.dp)) {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("📊  Statistics & Elo", color = VColors.Text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text("View ›", color = VColors.Gold, fontWeight = FontWeight.Bold)
                        }
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                            Stat("Games", stats.played.toString()); Stat("Wins", stats.wins.toString(), VColors.Good)
                            Stat("Draws", stats.draws.toString(), VColors.TextDim); Stat("Losses", stats.losses.toString(), VColors.Bad)
                            Stat("Solved", stats.puzzlesSolved.toString(), VColors.Teal)
                        }
                      }
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Stat(label: String, value: String, color: Color = VColors.Gold) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = color, fontWeight = FontWeight.Black, fontSize = 20.sp)
        Text(label, color = VColors.TextDim, fontSize = 11.sp)
    }
}

@Composable
private fun BigMenuCard(title: String, subtitle: String, piece: String, accent: Brush, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth().height(96.dp), onClick = onClick, glow = accent) {
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0x22000000), Color.Transparent))))
        Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(62.dp).clip(RoundedCornerShape(18.dp)).background(accent), contentAlignment = Alignment.Center) {
                PieceIcon(piece, 50.dp, themeId = "classic")
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = VColors.Text)
                Text(subtitle, color = VColors.TextDim, fontSize = 13.sp)
            }
            Text("›", color = VColors.Gold, fontSize = 34.sp)
        }
    }
}

@Composable
private fun SmallMenuCard(title: String, subtitle: String, piece: String, modifier: Modifier, onClick: () -> Unit) {
    GlassCard(modifier.height(118.dp), onClick = onClick) {
        Column(Modifier.fillMaxSize().padding(14.dp)) {
            PieceIcon(piece, 40.dp, themeId = "royal")
            Spacer(Modifier.weight(1f))
            Text(title, style = MaterialTheme.typography.titleMedium, color = VColors.Text)
            Text(subtitle, color = VColors.TextDim, fontSize = 12.sp)
        }
    }
}

/** Unfinished game saved on this device: resume it or discard it. */
@Composable
private fun ResumeCard(g: com.vchess.app.data.ActiveGame, onResume: () -> Unit) {
    val title = when (g.mode) {
        "ENGINE" -> "vs ${com.vchess.app.engine.Difficulty.of(g.level).title}"
        "ONLINE" -> "Online vs ${g.online?.opponent ?: "opponent"}"
        else -> "Pass & Play"
    }
    val moveNo = (g.moves.size + 1) / 2
    GlassCard(Modifier.fillMaxWidth(), onClick = onResume, glow = VColors.tealBrush) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("▶", color = VColors.Teal, fontSize = 26.sp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Resume game", style = MaterialTheme.typography.titleMedium, color = VColors.Text)
                Text("$title • ${g.tc.format.title} ${g.tc.label} • move $moveNo", color = VColors.TextDim, fontSize = 12.sp)
            }
            androidx.compose.material3.TextButton(onClick = {
                if (g.mode == "ONLINE") com.vchess.app.online.OnlineSession.leave()
                com.vchess.app.data.ActiveGameStore.clear()
            }) { Text("Discard", color = VColors.TextDim) }
        }
    }
}
