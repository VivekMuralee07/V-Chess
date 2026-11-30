package com.vchess.app.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.chess.GameFormat
import com.vchess.app.data.RatedGame
import com.vchess.app.data.Ratings
import com.vchess.app.engine.Difficulty
import com.vchess.app.ui.components.ChartColors
import com.vchess.app.ui.components.FormDots
import com.vchess.app.ui.components.GlassCard
import com.vchess.app.ui.components.LegendItem
import com.vchess.app.ui.components.RatingLineChart
import com.vchess.app.ui.components.RatingSeries
import com.vchess.app.ui.components.ResultBar
import com.vchess.app.ui.components.ResultDonut
import com.vchess.app.ui.theme.VColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val ratedFormats = listOf(GameFormat.BULLET, GameFormat.BLITZ, GameFormat.RAPID, GameFormat.CLASSICAL, GameFormat.UNLIMITED)
private fun levelName(l: Int) = Difficulty.of(l).let { "${it.emoji} ${it.title}" }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(onBack: (() -> Unit)? = null) {
    val all by Ratings.games.collectAsState()
    var level by rememberSaveable { mutableStateOf<Int?>(null) }
    var format by rememberSaveable { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    val games = all.filter { (level == null || it.level == level) && (format == null || it.format == format) }

    ScreenScaffold("Statistics", onBack) {
        Text("Games vs the computer. Each difficulty level and time format has its own Elo rating.",
            color = VColors.TextDim, fontSize = 13.sp)
        Spacer(Modifier.height(12.dp))

        // ---- Filters: difficulty dropdown + format chips ----
        ExposedDropdownMenuBox(expanded = menuOpen, onExpandedChange = { menuOpen = it }) {
            OutlinedTextField(
                value = level?.let { "Level $it · ${levelName(it)} (${Difficulty.of(it).elo})" } ?: "All difficulty levels",
                onValueChange = {}, readOnly = true, label = { Text("Difficulty") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = menuOpen) },
                modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            )
            ExposedDropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(text = { Text("All difficulty levels") }, onClick = { level = null; menuOpen = false })
                Difficulty.entries.forEach { d ->
                    val n = all.count { it.level == d.level }
                    DropdownMenuItem(
                        text = { Text("Level ${d.level} · ${d.emoji} ${d.title} (${d.elo})" + if (n > 0) "  •  $n games" else "") },
                        onClick = { level = d.level; menuOpen = false })
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item { Chip("All formats", format == null) { format = null } }
            items(ratedFormats) { f -> Chip(f.title, format == f.name) { format = f.name } }
        }

        if (games.isEmpty()) {
            Spacer(Modifier.height(16.dp))
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("📊", fontSize = 40.sp)
                    Text("No rated games here yet", color = VColors.Text, fontWeight = FontWeight.Bold)
                    Text("Finish a game against the computer to start this rating at ${Ratings.START}.",
                        color = VColors.TextDim, fontSize = 13.sp)
                }
            }
            BottomSpacer(); return@ScreenScaffold
        }

        // ---- Rating headline ----
        val lv = level; val fm = format
        SectionTitle(if (lv != null && fm != null) "Your rating" else "Your ratings")
        if (lv != null && fm != null) RatingHero(games, lv, GameFormat.valueOf(fm)) else RatingsTable(games)

        // ---- Tiles ----
        val wins = games.count { it.isWin }; val draws = games.count { it.isDraw }; val losses = games.count { it.isLoss }
        SectionTitle("Overview")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Games", games.size.toString(), Modifier.weight(1f))
            StatTile("Win rate", "${wins * 100 / games.size}%", Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Best win streak", bestStreak(games).toString(), Modifier.weight(1f))
            StatTile("Avg. length", "${games.map { (it.plies + 1) / 2 }.average().toInt()} moves", Modifier.weight(1f))
        }

        // ---- Elo graph ----
        SectionTitle("Elo over time")
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                val series = ratingSeries(games)
                RatingLineChart(series)
                if (series.size > 1) {
                    Spacer(Modifier.height(6.dp))
                    series.forEach { LegendItem(it.color, it.label, it.points.last().second.toString()) }
                    val buckets = games.groupBy { it.level to it.format }.size
                    if (buckets > series.size) Text("Showing your ${series.size} most-played of $buckets ratings. Pick a level and format to see one in full.",
                        color = VColors.TextDim, fontSize = 11.sp)
                }
                Text("Tap or drag on the chart to see each game.", color = VColors.TextDim, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }

        // ---- Results donut ----
        SectionTitle("Results")
        GlassCard(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                ResultDonut(wins, draws, losses)
                Spacer(Modifier.width(20.dp))
                Column {
                    LegendItem(ChartColors.win, "Wins", wins.toString())
                    LegendItem(ChartColors.draw, "Draws", draws.toString())
                    LegendItem(ChartColors.loss, "Losses", losses.toString())
                }
            }
        }

        // ---- Breakdown bars ----
        SectionTitle(if (lv == null) "By difficulty level" else "By time format")
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                val groups: List<Pair<String, List<RatedGame>>> = if (lv == null)
                    games.groupBy { it.level }.toSortedMap().map { (l, g) -> "Lv $l ${Difficulty.of(l).title}" to g }
                else ratedFormats.mapNotNull { f -> games.filter { it.format == f.name }.takeIf { it.isNotEmpty() }?.let { f.title to it } }
                val max = groups.maxOf { it.second.size }
                groups.forEach { (label, g) -> ResultBar(label, g.count { it.isWin }, g.count { it.isDraw }, g.count { it.isLoss }, max) }
                Spacer(Modifier.height(6.dp))
                Text("Bar length = games played; the numbers are wins-draws-losses.", color = VColors.TextDim, fontSize = 11.sp)
            }
        }

        // ---- Colour split ----
        SectionTitle("By colour")
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                val w = games.filter { it.playerWhite }; val b = games.filter { !it.playerWhite }
                val max = maxOf(w.size, b.size)
                ResultBar("As White", w.count { it.isWin }, w.count { it.isDraw }, w.count { it.isLoss }, max)
                ResultBar("As Black", b.count { it.isWin }, b.count { it.isDraw }, b.count { it.isLoss }, max)
            }
        }

        // ---- Form + recent games ----
        SectionTitle("Recent form")
        FormDots(games.takeLast(12).map { it.score })
        SectionTitle("Recent rated games")
        val fmt = remember { SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()) }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            games.takeLast(10).reversed().forEach { g -> RecentGameRow(g, fmt) }
        }
        BottomSpacer()
    }
}

@Composable
private fun RatingHero(games: List<RatedGame>, level: Int, format: GameFormat) {
    val last = games.last()
    val peak = games.maxOf { it.ratingAfter }
    val provisional = games.size < 10
    GlassCard(Modifier.fillMaxWidth(), glow = com.vchess.app.ui.theme.VColors.goldBrush) {
        Column(Modifier.padding(18.dp)) {
            Text("${levelName(level)} · ${format.title}", color = VColors.TextDim, fontSize = 13.sp)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(last.ratingAfter.toString(), color = VColors.Gold, fontSize = 48.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.width(10.dp))
                DeltaText(last.delta, Modifier.padding(bottom = 10.dp), 18)
                if (provisional) Text("  provisional", color = VColors.TextDim, fontSize = 12.sp, modifier = Modifier.padding(bottom = 12.dp))
            }
            Text("Peak $peak • ${games.size} games • opponent ${Difficulty.of(level).elo}", color = VColors.TextDim, fontSize = 12.sp)
        }
    }
}

/** Table view of every rating in the current filter (doubles as the chart's accessible table). */
@Composable
private fun RatingsTable(games: List<RatedGame>) {
    val buckets = games.groupBy { it.level to it.format }.entries.sortedWith(compareBy({ it.key.first }, { ratedFormats.indexOfFirst { f -> f.name == it.key.second } }))
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                Text("Level", color = VColors.TextDim, fontSize = 11.sp, modifier = Modifier.weight(1f))
                Text("Format", color = VColors.TextDim, fontSize = 11.sp, modifier = Modifier.width(76.dp))
                Text("Elo", color = VColors.TextDim, fontSize = 11.sp, modifier = Modifier.width(60.dp))
                Text("Games", color = VColors.TextDim, fontSize = 11.sp, modifier = Modifier.width(48.dp))
            }
            buckets.forEach { (key, g) ->
                val (l, f) = key
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(levelName(l), color = VColors.Text, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1)
                    Text(GameFormat.valueOf(f).title, color = VColors.TextDim, fontSize = 13.sp, modifier = Modifier.width(76.dp))
                    Text(g.last().ratingAfter.toString(), color = VColors.Gold, fontWeight = FontWeight.Black, fontSize = 15.sp, modifier = Modifier.width(60.dp))
                    Text(g.size.toString(), color = VColors.Text, fontSize = 13.sp, modifier = Modifier.width(48.dp))
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier) {
    GlassCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Text(value, color = VColors.Text, fontWeight = FontWeight.Black, fontSize = 22.sp)
            Text(label, color = VColors.TextDim, fontSize = 12.sp)
        }
    }
}

@Composable
private fun DeltaText(delta: Int, modifier: Modifier = Modifier, size: Int = 14) {
    val (txt, c) = when {
        delta > 0 -> "▲ +$delta" to ChartColors.win
        delta < 0 -> "▼ $delta" to ChartColors.loss
        else -> "± 0" to VColors.TextDim
    }
    Text(txt, color = c, fontWeight = FontWeight.Bold, fontSize = size.sp, modifier = modifier)
}

@Composable
private fun RecentGameRow(g: RatedGame, fmt: SimpleDateFormat) {
    GlassCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            val (c, l) = when { g.isWin -> ChartColors.win to "W"; g.isDraw -> ChartColors.draw to "D"; else -> ChartColors.loss to "L" }
            Box(Modifier.size(28.dp).clip(CircleShape).background(c), contentAlignment = Alignment.Center) {
                Text(l, color = Color.White, fontWeight = FontWeight.Black, fontSize = 12.sp)
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("vs ${levelName(g.level)} · ${g.gameFormat.title}", color = VColors.Text, fontSize = 13.sp, maxLines = 1)
                Text("${fmt.format(Date(g.date))} • ${g.reason} • ${if (g.playerWhite) "White" else "Black"}", color = VColors.TextDim, fontSize = 11.sp, maxLines = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(g.ratingAfter.toString(), color = VColors.Text, fontWeight = FontWeight.Bold)
                DeltaText(g.delta, size = 12)
            }
        }
    }
}

private fun bestStreak(games: List<RatedGame>): Int {
    var best = 0; var cur = 0
    games.forEach { if (it.isWin) { cur++; best = maxOf(best, cur) } else cur = 0 }
    return best
}

/** One line per (level, format) rating; at most three (fixed colour order), the most-played. */
private fun ratingSeries(games: List<RatedGame>): List<RatingSeries> {
    val indexed = games.withIndex()
    val buckets = indexed.groupBy { it.value.level to it.value.format }
    val chosen = buckets.entries.sortedByDescending { it.value.size }.take(3)
        .sortedWith(compareBy({ it.key.first }, { ratedFormats.indexOfFirst { f -> f.name == it.key.second } }))
    return chosen.mapIndexed { i, (key, list) ->
        val (l, f) = key
        val pts = mutableListOf<Pair<Int, Int>>(); val notes = mutableListOf<String>()
        val first = list.first()
        pts += first.index to first.value.ratingBefore; notes += "start"
        list.forEach { (idx, g) ->
            pts += (idx + 1) to g.ratingAfter
            notes += "${if (g.isWin) "Win" else if (g.isDraw) "Draw" else "Loss"} (${if (g.delta >= 0) "+" else ""}${g.delta})"
        }
        RatingSeries("Lv $l ${Difficulty.of(l).title} · ${GameFormat.valueOf(f).title}", ChartColors.series[i], pts, notes)
    }
}
