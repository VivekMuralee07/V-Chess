package com.vchess.app.ui.screens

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.data.Prefs
import com.vchess.app.data.Ratings
import com.vchess.app.ui.components.BotAvatar
import com.vchess.app.ui.components.BotPersonas
import com.vchess.app.ui.components.GlassCard
import com.vchess.app.ui.components.PlayerAvatar
import com.vchess.app.ui.components.PlayerAvatars
import com.vchess.app.ui.theme.VColors
import com.vchess.app.update.AppUpdater

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(go: (String) -> Unit, selectTab: (String) -> Unit) {
    val s by Prefs.settings.collectAsState()
    val stats by Prefs.stats.collectAsState()
    val rated by Ratings.games.collectAsState()
    ScreenScaffold("Profile", onBack = null) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            PlayerAvatar(96.dp)
            Spacer(Modifier.height(10.dp))
            Text(s.playerName, style = MaterialTheme.typography.headlineMedium, color = VColors.Text)
            Text("${stats.played} games · ${stats.wins} wins · puzzle rating ${stats.puzzleRating}", color = VColors.TextDim, fontSize = 13.sp)
        }

        SectionTitle("Name")
        OutlinedTextField(s.playerName, { v -> Prefs.update { it.copy(playerName = v.take(20)) } }, Modifier.fillMaxWidth(), singleLine = true)

        SectionTitle("Avatar")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PlayerAvatars.emblems.forEach { e ->
                val sel = e == s.avatarEmoji
                Box(Modifier.size(44.dp).clip(CircleShape).background(if (sel) VColors.AccentSoft else VColors.SurfaceHi)
                    .border(2.dp, if (sel) VColors.Accent else VColors.Outline, CircleShape)
                    .clickable { Prefs.update { it.copy(avatarEmoji = e) } }, contentAlignment = Alignment.Center) {
                    Text(e, fontSize = 20.sp, color = VColors.Text)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PlayerAvatars.colors.forEachIndexed { i, (top, bottom) ->
                Box(Modifier.size(32.dp).clip(CircleShape).background(Brush.linearGradient(listOf(top, bottom)))
                    .border(3.dp, if (i == s.avatarColor) VColors.Text else VColors.Bg, CircleShape)
                    .clickable { Prefs.update { it.copy(avatarColor = i) } })
            }
        }

        SectionTitle("Best ratings")
        val best = rated.groupBy { it.level to it.format }.values.map { it.last() }.sortedByDescending { it.ratingAfter }.take(3)
        if (best.isEmpty()) Text("Finish a rated game vs the computer to earn your first rating.", color = VColors.TextDim, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            best.forEach { g ->
                GlassCard(Modifier.weight(1f), onClick = { selectTab("stats") }) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        BotAvatar(g.level, 36.dp, showLevel = false)
                        Text(g.ratingAfter.toString(), color = VColors.Text, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text("${BotPersonas.of(g.level).name} · ${g.gameFormat.title}", color = VColors.TextDim, fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }

        SectionTitle("Appearance")
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(VColors.SurfaceHi).padding(3.dp)) {
            listOf("system" to "System", "light" to "Light", "dark" to "Dark", "colorful" to "Colorful").forEach { (id, label) ->
                val sel = s.themeMode == id
                Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (sel) VColors.Surface else androidx.compose.ui.graphics.Color.Transparent)
                    .clickable { Prefs.update { it.copy(themeMode = id) } }.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                    Text(label, color = if (sel) VColors.Text else VColors.TextDim, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal)
                }
            }
        }

        SectionTitle("More")
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LinkRow("Settings", "Board, pieces, sounds, AI coach, updates") { go("settings") }
            LinkRow("Game history", "Review and analyze your games") { go("history") }
            LinkRow("Statistics", "Ratings, charts and records") { selectTab("stats") }
        }
        Spacer(Modifier.height(16.dp))
        Text("V-Chess ${AppUpdater.currentVersion}", color = VColors.TextDim, fontSize = 12.sp, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        BottomSpacer()
    }
}

@Composable
private fun LinkRow(title: String, sub: String, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = VColors.Text, fontWeight = FontWeight.SemiBold)
                Text(sub, color = VColors.TextDim, fontSize = 12.sp)
            }
            Text("›", color = VColors.TextDim, fontSize = 22.sp)
        }
    }
}
