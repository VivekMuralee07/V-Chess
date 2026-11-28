package com.vchess.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.chess.ChessModel
import com.vchess.app.data.SavedGame
import com.vchess.app.data.SavedGames
import com.vchess.app.ui.components.GlassCard
import com.vchess.app.ui.components.GlowButton
import com.vchess.app.ui.components.PieceIcon
import com.vchess.app.ui.theme.VColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val games by SavedGames.games.collectAsState()
    var pgn by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var parsing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val fmt = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()) }
    ScreenScaffold("Review & Analyze", onBack) {
        SectionTitle("Analyze a PGN")
        OutlinedTextField(pgn, { pgn = it }, Modifier.fillMaxWidth().height(110.dp), placeholder = { Text("Paste PGN or moves: 1. e4 e5 2. Nf3 …") })
        err?.let { Text(it, color = VColors.Bad, fontSize = 12.sp) }
        Spacer(Modifier.height(8.dp))
        GlowButton(if (parsing) "Reading moves…" else "Analyze PGN", Modifier.fillMaxWidth(), enabled = !parsing) {
            parsing = true
            scope.launch {
                // SAN parsing replays the game with chess-core: do it off the UI thread.
                val g = withContext(Dispatchers.Default) { importPgn(pgn) }
                parsing = false
                if (g == null) err = "Couldn't read those moves." else { err = null; SavedGames.add(g); onOpen(g.id) }
            }
        }
        SectionTitle("Your games (${games.size})")
        if (games.isEmpty()) Text("Finished games appear here for review.", color = VColors.TextDim)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            games.forEach { g ->
                GlassCard(Modifier.fillMaxWidth(), onClick = { onOpen(g.id) }) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        PieceIcon(when (g.mode) { "engine" -> "bQ"; "online" -> "wN"; else -> "wK" }, 36.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${g.white} vs ${g.black}", color = VColors.Text, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("${g.result} • ${g.reason} • ${g.moves.size / 2 + g.moves.size % 2} moves", color = VColors.TextDim, fontSize = 12.sp)
                            Text(fmt.format(Date(g.date)) + " • " + g.timeControl, color = VColors.TextDim, fontSize = 11.sp)
                        }
                        val res = when {
                            g.playerIsWhite == null -> "•"
                            g.result == "1/2-1/2" -> "½"
                            (g.result == "1-0") == g.playerIsWhite -> "W"
                            else -> "L"
                        }
                        Text(res, color = when (res) { "W" -> VColors.Good; "L" -> VColors.Bad; else -> VColors.Gold }, fontWeight = FontWeight.Black, fontSize = 20.sp)
                        IconButton(onClick = { SavedGames.delete(g.id) }) { Icon(Icons.Filled.Delete, "Delete", tint = VColors.TextDim) }
                    }
                }
            }
        }
        BottomSpacer()
    }
}

/** Parses PGN movetext (headers, comments, NAGs and move numbers are ignored). */
fun importPgn(text: String): SavedGame? {
    val tags = Regex("""\[(\w+)\s+"([^"]*)"]""").findAll(text).associate { it.groupValues[1] to it.groupValues[2] }
    val startFen = tags["FEN"]?.takeIf { ChessModel.isValidFen(it) } ?: com.vchess.app.chess.START_FEN
    val body = text.replace(Regex("""\[[^]]*]"""), " ").replace(Regex("""\{[^}]*}"""), " ").replace(Regex("""\([^)]*\)"""), " ")
        .replace(Regex("""\$\d+"""), " ")
    val sans = body.split(Regex("\\s+")).map { it.replace(Regex("""^\d+\.+"""), "") }
        .filter { it.isNotBlank() && it !in setOf("1-0", "0-1", "1/2-1/2", "*") }
    if (sans.isEmpty()) return null
    val ucis = ChessModel.sanListToUci(sans, startFen) ?: return null
    val m = ChessModel(startFen); ucis.forEach { m.play(it) }
    val result = tags["Result"] ?: m.outcome()?.resultString ?: "*"
    val id = System.currentTimeMillis()
    return SavedGame(id, id, "import", tags["White"] ?: "White", tags["Black"] ?: "Black", result, m.outcome()?.reason?.label ?: "Imported",
        startFen, ucis, m.pgn(mapOf("White" to (tags["White"] ?: "White"), "Black" to (tags["Black"] ?: "Black")), result), tags["TimeControl"] ?: "-")
}
