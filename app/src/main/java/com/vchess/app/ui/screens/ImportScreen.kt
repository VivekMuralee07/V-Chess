package com.vchess.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.data.GameImport
import com.vchess.app.data.Prefs
import com.vchess.app.data.SavedGame
import com.vchess.app.data.SavedGames
import com.vchess.app.ui.components.GlassCard
import com.vchess.app.ui.components.GlowButton
import com.vchess.app.ui.theme.VColors
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** Import your recent games from Lichess or Chess.com and review them with the engine and AI coach. */
@Composable
fun ImportScreen(onBack: () -> Unit, analyse: (Long) -> Unit) {
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf(GameImport.Source.entries.firstOrNull { it.name == Prefs.getString("importSource") } ?: GameImport.Source.LICHESS) }
    var user by remember { mutableStateOf(Prefs.getString("importUser") ?: "") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var games by remember { mutableStateOf<List<SavedGame>>(emptyList()) }
    var added by remember { mutableStateOf<Int?>(null) }

    fun fetch() {
        if (loading) return
        loading = true; error = null; added = null
        Prefs.putString("importUser", user.trim()); Prefs.putString("importSource", source.name)
        scope.launch {
            try {
                val list = GameImport.fetch(source, user)
                games = list
                added = SavedGames.addAll(list)
                if (list.isEmpty()) error = "No games found for ${user.trim()}"
            } catch (e: GameImport.ImportException) {
                error = e.message
            } catch (e: Exception) {
                error = "Couldn't reach ${source.label}. Check your connection."
            }
            loading = false
        }
    }

    ScreenScaffold("Import games", onBack) {
        Text("Fetch your last 20 games and review them with Stockfish and the AI coach. Games are saved to your history.",
            color = VColors.TextDim, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GameImport.Source.entries.forEach { s -> Chip(s.label, source == s, Modifier.weight(1f)) { source = s } }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(user, { user = it.take(30) }, Modifier.fillMaxWidth(), label = { Text("${source.label} username") }, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { fetch() }))
        Spacer(Modifier.height(10.dp))
        GlowButton(if (loading) "Fetching…" else "Fetch games", Modifier.fillMaxWidth(), enabled = !loading && user.isNotBlank()) { fetch() }
        if (loading) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(10.dp))
            Text("Downloading from ${source.label}…", color = VColors.TextDim)
        }
        error?.let { Text(it, color = VColors.Bad, modifier = Modifier.padding(top = 10.dp)) }
        added?.let { n -> if (games.isNotEmpty()) Text(if (n > 0) "Saved $n new game(s) to your history." else "All of these games were already in your history.",
            color = VColors.Teal, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)) }

        if (games.isNotEmpty()) {
            SectionTitle("Tap a game to review it")
            val saved = SavedGames.games.value
            games.forEach { g ->
                // The stored copy may have a different id if it was imported before.
                val stored = saved.firstOrNull { it.white == g.white && it.black == g.black && it.moves == g.moves } ?: g
                ImportedGameRow(stored) { analyse(stored.id) }
                Spacer(Modifier.height(8.dp))
            }
        }
        BottomSpacer()
    }
}

@Composable
private fun ImportedGameRow(g: SavedGame, onClick: () -> Unit) {
    val me = g.playerIsWhite
    val score = when (g.result) { "1-0" -> if (me == false) 0.0 else 1.0; "0-1" -> if (me == false) 1.0 else 0.0; "1/2-1/2" -> 0.5; else -> -1.0 }
    val (label, color) = when {
        me == null -> g.result to VColors.TextDim
        score == 1.0 -> "Won" to VColors.Good
        score == 0.0 -> "Lost" to VColors.Bad
        score == 0.5 -> "Draw" to VColors.Amber
        else -> g.result to VColors.TextDim
    }
    GlassCard(Modifier.fillMaxWidth().clickable(onClick = onClick).semantics { role = Role.Button }) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${g.white} vs ${g.black}", color = VColors.Text, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(g.date))} · ${g.timeControl} · ${(g.moves.size + 1) / 2} moves · ${g.reason}",
                    color = VColors.TextDim, fontSize = 12.sp, maxLines = 1)
            }
            Text(label, color = color, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Text("›", color = VColors.TextDim, fontSize = 20.sp)
        }
    }
}

