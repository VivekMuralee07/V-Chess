package com.vchess.app.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboard
import kotlinx.coroutines.launch
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.chess.TimeControl
import com.vchess.app.data.Prefs
import com.vchess.app.online.OnlineEvent
import com.vchess.app.online.OnlineSession
import com.vchess.app.online.OnlineStatus
import com.vchess.app.ui.components.GlassCard
import com.vchess.app.ui.components.GlowButton
import com.vchess.app.ui.theme.VColors

@Composable
fun OnlineScreen(onBack: () -> Unit, onGameStart: () -> Unit, onWatch: () -> Unit = {}) {
    val settings by Prefs.settings.collectAsState()
    val status by OnlineSession.status.collectAsState()
    val code by OnlineSession.roomCode.collectAsState()
    val lobby by OnlineSession.lobby.collectAsState()
    val live by OnlineSession.live.collectAsState()
    val searching by OnlineSession.quickSearching.collectAsState()
    var name by remember { mutableStateOf(settings.playerName) }
    var tc by remember { mutableStateOf(TimeControl(300, 3)) }
    var color by remember { mutableStateOf("random") }
    var public by remember { mutableStateOf(true) }
    var joinCode by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val clipboard = LocalClipboard.current
    val clipScope = androidx.compose.runtime.rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        OnlineSession.configure(settings.playerName, settings.brokerUrl)
        OnlineSession.refreshLobby()
        OnlineSession.events.collect {
            when (it) {
                is OnlineEvent.Started -> onGameStart()
                is OnlineEvent.Error -> error = it.message
                else -> {}
            }
        }
    }
    fun saveName() { if (name.isNotBlank()) Prefs.update { s -> s.copy(playerName = name.trim()) }; OnlineSession.configure(name, settings.brokerUrl) }

    ScreenScaffold("Play Online", { OnlineSession.leave(); onBack() }, actions = {
        IconButton(onClick = { OnlineSession.refreshLobby() }) { Icon(Icons.Filled.Refresh, "Refresh", tint = VColors.Text) }
    }) {
        error?.let {
            GlassCard(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Text("⚠  $it", color = VColors.Ember, modifier = Modifier.padding(14.dp))
            }
        }
        if (searching) {
            SearchingCard(tc) { OnlineSession.leave() }
            return@ScreenScaffold
        }
        if (status == OnlineStatus.WAITING_FOR_OPPONENT && code != null) {
            WaitingCard(code!!, public, tc, onCopy = { val c = code!!; clipScope.launch { clipboard.setClipEntry(androidx.compose.ui.platform.ClipEntry(android.content.ClipData.newPlainText("V-Chess room code", c))) } }, onShare = {
                val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_TEXT, "Play chess with me on V-Chess! Room code: $code")
                context.startActivity(android.content.Intent.createChooser(i, "Invite a friend"))
            }, onCancel = { OnlineSession.leave() })
            return@ScreenScaffold
        }
        if (status == OnlineStatus.JOINING || status == OnlineStatus.CONNECTING) {
            GlassCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(26.dp), color = VColors.Teal, strokeWidth = 3.dp)
                    Spacer(Modifier.width(14.dp))
                    Text(if (status == OnlineStatus.CONNECTING) "Connecting to server…" else "Joining room ${code ?: ""}…", color = VColors.Text)
                }
            }
        }

        SectionTitle("Your name")
        OutlinedTextField(name, { name = it.take(20) }, Modifier.fillMaxWidth(), singleLine = true)

        SectionTitle("Quick pair")
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Text("Get matched with anyone looking for a game with the same time control.", color = VColors.TextDim, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                TimeControlPicker(tc, { tc = it }, allowUnlimited = false)
                Spacer(Modifier.height(12.dp))
                GlowButton("⚡ Find an opponent", Modifier.fillMaxWidth(), brush = VColors.tealBrush) {
                    error = null; saveName(); OnlineSession.quickPair(tc)
                }
            }
        }

        SectionTitle("Join a room")
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(joinCode, { joinCode = it.uppercase().filter { c -> c.isLetterOrDigit() }.take(6) }, Modifier.weight(1f),
                placeholder = { Text("ROOM CODE") }, singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 20.sp, letterSpacing = 6.sp, color = VColors.Text),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters))
            Spacer(Modifier.width(10.dp))
            GlowButton("Join", enabled = joinCode.length == 6) { error = null; saveName(); OnlineSession.join(joinCode) }
        }

        SectionTitle("Public rooms (${lobby.size})")
        if (lobby.isEmpty()) Text("No open public rooms right now — create one below and share the code!", color = VColors.TextDim, fontSize = 13.sp)
        lobby.forEach { room ->
            GlassCard(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = { error = null; saveName(); OnlineSession.join(room.code) }) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(5.dp)).background(VColors.Good))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(room.host + if (room.quick) "  ⚡" else "", color = VColors.Text, fontWeight = FontWeight.Bold)
                        Text("${room.tc.format.title} ${room.tc.label} • host plays ${room.hostColor}", color = VColors.TextDim, fontSize = 12.sp)
                    }
                    Text(room.code, color = VColors.Gold, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
                }
            }
        }

        SectionTitle("Watch live games (${live.size})")
        if (live.isEmpty()) Text("No public games in progress right now.", color = VColors.TextDim, fontSize = 13.sp)
        live.forEach { g ->
            GlassCard(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = { error = null; OnlineSession.watch(g); onWatch() }) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("👁", fontSize = 18.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${g.white} vs ${g.black}", color = VColors.Text, fontWeight = FontWeight.Bold)
                        Text("${g.tc.format.title} ${g.tc.label}", color = VColors.TextDim, fontSize = 12.sp)
                    }
                    Text("Watch", color = VColors.Teal, fontWeight = FontWeight.Bold)
                }
            }
        }

        SectionTitle("Create a room")
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Public room", color = VColors.Text, fontWeight = FontWeight.SemiBold)
                        Text(if (public) "Listed in the lobby — anyone can join" else "Private — only people with the code", color = VColors.TextDim, fontSize = 12.sp)
                    }
                    Switch(public, { public = it })
                }
                Spacer(Modifier.height(12.dp))
                ColorPicker(color) { color = it }
                Spacer(Modifier.height(12.dp))
                TimeControlPicker(tc, { tc = it }, allowUnlimited = false)
                Spacer(Modifier.height(16.dp))
                GlowButton("Create room", Modifier.fillMaxWidth()) {
                    error = null; saveName(); OnlineSession.host(tc, color, public)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("Multiplayer uses a public MQTT relay (configurable in Settings). Moves are relayed in real time; no account needed.",
            color = VColors.TextDim, fontSize = 11.sp)
        BottomSpacer()
    }
}

@Composable
private fun SearchingCard(tc: TimeControl, onCancel: () -> Unit) {
    val t = rememberInfiniteTransition(label = "search")
    val r by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "r")
    GlassCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(150.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(150.dp)) {
                    for (k in 0..2) {
                        val p = (r + k / 3f) % 1f
                        drawCircle(VColors.Gold.copy(alpha = (1 - p) * 0.8f), radius = size.minDimension / 2 * p, style = Stroke(4f))
                    }
                }
                com.vchess.app.ui.components.PieceIcon("bN", 54.dp)
            }
            Text("Looking for an opponent…", style = MaterialTheme.typography.titleMedium, color = VColors.Text)
            Text("${tc.format.title} ${tc.label} · Quick pair", color = VColors.TextDim, fontSize = 12.sp)
            Spacer(Modifier.height(14.dp))
            GlowButton("Cancel", brush = VColors.emberBrush, textColor = Color.White, onClick = onCancel)
        }
    }
}

@Composable
private fun WaitingCard(code: String, public: Boolean, tc: TimeControl, onCopy: () -> Unit, onShare: () -> Unit, onCancel: () -> Unit) {
    val t = rememberInfiniteTransition(label = "radar")
    val r by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2000, easing = LinearEasing)), label = "r")
    val glow by t.animateFloat(0.5f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "g")
    GlassCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(150.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(150.dp)) {
                    for (k in 0..2) {
                        val p = (r + k / 3f) % 1f
                        drawCircle(VColors.Teal.copy(alpha = (1 - p) * 0.8f), radius = size.minDimension / 2 * p, style = Stroke(4f))
                    }
                    drawCircle(VColors.Teal.copy(alpha = 0.25f), radius = size.minDimension * 0.18f, center = Offset(size.width / 2, size.height / 2))
                }
                com.vchess.app.ui.components.PieceIcon("wN", 54.dp)
            }
            Text("Waiting for an opponent…", style = MaterialTheme.typography.titleMedium, color = VColors.Text)
            Spacer(Modifier.height(12.dp))
            Text("ROOM CODE", color = VColors.TextDim, fontSize = 11.sp, letterSpacing = 3.sp)
            Text(code, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 44.sp, letterSpacing = 8.sp,
                color = VColors.Gold.copy(alpha = glow))
            Text("${tc.format.title} ${tc.label} • ${if (public) "Public" else "Private"} room", color = VColors.TextDim, fontSize = 12.sp)
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconButton(onClick = onCopy, Modifier.clip(RoundedCornerShape(12.dp)).background(VColors.SurfaceHi)) {
                    Icon(Icons.Filled.ContentCopy, "Copy code", tint = VColors.Text)
                }
                IconButton(onClick = onShare, Modifier.clip(RoundedCornerShape(12.dp)).background(VColors.SurfaceHi)) {
                    Icon(Icons.Filled.Share, "Share code", tint = VColors.Text)
                }
            }
            Spacer(Modifier.height(10.dp))
            GlowButton("Cancel", brush = VColors.emberBrush, textColor = Color.White, onClick = onCancel)
        }
    }
}
