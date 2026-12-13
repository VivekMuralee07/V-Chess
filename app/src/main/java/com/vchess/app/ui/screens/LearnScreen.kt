package com.vchess.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.ui.components.GlassCard
import com.vchess.app.ui.components.PieceIcon
import com.vchess.app.ui.theme.VColors

@Composable
fun LearnScreen(go: (String) -> Unit, selectTab: (String) -> Unit, startDrill: (com.vchess.app.data.EndgameDrill) -> Unit = {}) {
    ScreenScaffold("Learn", onBack = null) {
        Text("Rules, strategy and training, with animated board diagrams.", color = VColors.TextDim, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Shortcut("Puzzles by theme", "Forks, pins, mates…", "bN", Modifier.weight(1f)) { selectTab("puzzles") }
            Shortcut("Analyze a game", "Paste a PGN", "wB", Modifier.weight(1f)) { go("history") }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Shortcut("Board editor", "Set up any position", "wR", Modifier.weight(1f)) { go("editor") }
            Shortcut("Opening trainer", "Guides & repertoire", "wN", Modifier.weight(1f)) { selectTab("openings") }
        }
        val done = com.vchess.app.data.Endgames.done
        SectionTitle("Endgame trainer")
        Text("Play each position against full-strength Stockfish. ${done.size}/${com.vchess.app.data.Endgames.drills.size} completed.",
            color = VColors.TextDim, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            com.vchess.app.data.Endgames.drills.forEach { d ->
                GlassCard(Modifier.fillMaxWidth(), onClick = { startDrill(d) }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(if (d.id in done) VColors.Good.copy(alpha = 0.25f) else VColors.SurfaceHi),
                            contentAlignment = Alignment.Center) {
                            if (d.id in done) Text("✓", color = VColors.Good, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            else PieceIcon(if (d.playerWhite) "wK" else "bK", 30.dp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(d.title, color = VColors.Text, fontWeight = FontWeight.SemiBold)
                            Text("${d.level} · ${if (d.goal == "win") "win" else "draw"} as ${if (d.playerWhite) "White" else "Black"}", color = VColors.Accent, fontSize = 12.sp)
                            Text(d.text, color = VColors.TextDim, fontSize = 12.sp, maxLines = 2)
                        }
                    }
                }
            }
        }
        SectionTitle("How to play")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            lessons.forEachIndexed { i, l ->
                GlassCard(Modifier.fillMaxWidth(), onClick = { go("tutorial/$i") }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).background(VColors.SurfaceHi), contentAlignment = Alignment.Center) {
                            PieceIcon(l.icon, 32.dp)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(l.title, color = VColors.Text, fontWeight = FontWeight.SemiBold)
                            Text(l.body.first().take(70) + "…", color = VColors.TextDim, fontSize = 12.sp, maxLines = 1)
                        }
                        Text("${i + 1}", color = VColors.TextDim, fontSize = 12.sp)
                    }
                }
            }
        }
        BottomSpacer()
    }
}

@Composable
private fun Shortcut(title: String, sub: String, piece: String, modifier: Modifier, onClick: () -> Unit) {
    GlassCard(modifier, onClick = onClick) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            PieceIcon(piece, 30.dp)
            Spacer(Modifier.height(8.dp))
            Text(title, color = VColors.Text, style = MaterialTheme.typography.titleMedium)
            Text(sub, color = VColors.TextDim, fontSize = 12.sp)
        }
    }
}
