package com.vchess.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.engine.EngineNets
import com.vchess.app.engine.StockfishBridge
import com.vchess.app.ui.theme.VColors

/** Shows the first-launch Stockfish download (progress, or a retry button if it failed). */
@Composable
fun EngineDownloadBanner(modifier: Modifier = Modifier, showWhenReady: Boolean = false) {
    if (!StockfishBridge.available) return
    val st by EngineNets.state.collectAsState()
    if (st == EngineNets.State.Ready && !showWhenReady) return
    val shape = RoundedCornerShape(12.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(VColors.Surface).border(1.dp, VColors.Outline, shape).padding(12.dp)) {
        when (val s = st) {
            is EngineNets.State.Downloading -> {
                Text("Downloading Stockfish 17.1 (78 MB)… ${(s.progress * 100).toInt()}%", color = VColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { s.progress }, Modifier.fillMaxWidth(), color = VColors.Accent, trackColor = VColors.SurfaceHi)
                Spacer(Modifier.height(4.dp))
                Text("You can already play: bots use the built-in engine until the download finishes.", color = VColors.TextDim, fontSize = 12.sp)
            }
            is EngineNets.State.Failed, EngineNets.State.Missing -> Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Stockfish isn't downloaded yet", color = VColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text((s as? EngineNets.State.Failed)?.message ?: "The full-strength engine (78 MB) is downloaded once.", color = VColors.TextDim, fontSize = 12.sp)
                }
                Spacer(Modifier.width(8.dp))
                GlowButton("Download", Modifier.width(120.dp)) { EngineNets.download() }
            }
            EngineNets.State.Ready -> Text("Stockfish 17.1 is installed.", color = VColors.Good, fontSize = 13.sp)
        }
    }
}
