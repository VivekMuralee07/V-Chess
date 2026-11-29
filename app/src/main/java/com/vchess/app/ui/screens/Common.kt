package com.vchess.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.chess.GameFormat
import com.vchess.app.chess.TimeControl
import com.vchess.app.ui.components.AnimatedBackground
import com.vchess.app.ui.theme.VColors

@Composable
fun ScreenScaffold(title: String, onBack: () -> Unit, scroll: Boolean = true, actions: @Composable () -> Unit = {},
                   content: @Composable ColumnScope.() -> Unit) {
    AnimatedBackground(pieces = false) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.clip(CircleShape).background(Color(0x22FFFFFF))) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = VColors.Text)
                }
                Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.headlineMedium, color = VColors.Text, modifier = Modifier.weight(1f))
                actions()
            }
            val m = Modifier.fillMaxSize().padding(horizontal = 12.dp)
            Column(if (scroll) m.verticalScroll(rememberScrollState()) else m, content = content)
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text.uppercase(), color = VColors.Gold, fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
}

@Composable
fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, sub: String? = null, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) VColors.Gold else Color(0x1FFFFFFF), label = "chip")
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(bg)
        .border(1.dp, if (selected) VColors.GoldLight else Color(0x22FFFFFF), RoundedCornerShape(14.dp))
        .clickable { onClick() }.padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, color = if (selected) Color(0xFF231800) else VColors.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            sub?.let { Text(it, color = if (selected) Color(0xAA231800) else VColors.TextDim, fontSize = 10.sp) }
        }
    }
}

private val formatIcons = mapOf(GameFormat.BULLET to "🚀", GameFormat.BLITZ to "⚡", GameFormat.RAPID to "⏱",
    GameFormat.CLASSICAL to "🏛", GameFormat.UNLIMITED to "∞")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimeControlPicker(selected: TimeControl, onSelect: (TimeControl) -> Unit, allowUnlimited: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TimeControl.presets.forEach { (format, list) ->
            if (format == GameFormat.UNLIMITED && !allowUnlimited) return@forEach
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${formatIcons[format]}  ${format.title}", color = VColors.Text, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.width(8.dp))
                Text(format.subtitle, color = VColors.TextDim, fontSize = 11.sp)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                list.forEach { tc ->
                    Chip(tc.label, tc == selected, sub = if (tc.isUnlimited) "no clock" else if (tc.incrementSeconds > 0) "+${tc.incrementSeconds}s/move" else "sudden death") { onSelect(tc) }
                }
            }
        }
    }
}

@Composable
fun ColorPicker(selected: String, onSelect: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf("white" to "wK", "random" to "", "black" to "bK").forEach { (id, code) ->
            Box(Modifier.weight(1f).height(76.dp).clip(RoundedCornerShape(18.dp))
                .background(if (selected == id) VColors.Gold.copy(alpha = 0.3f) else Color(0x1FFFFFFF))
                .border(2.dp, if (selected == id) VColors.Gold else Color(0x22FFFFFF), RoundedCornerShape(18.dp))
                .clickable { onSelect(id) }, contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (code.isNotEmpty()) com.vchess.app.ui.components.PieceIcon(code, 40.dp)
                    else Row { com.vchess.app.ui.components.PieceIcon("wK", 28.dp); com.vchess.app.ui.components.PieceIcon("bK", 28.dp) }
                    Text(id.replaceFirstChar { it.uppercase() }, color = VColors.Text, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
fun BottomSpacer() = Spacer(Modifier.height(28.dp))
