package com.vchess.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.chess.CatalogLine
import com.vchess.app.chess.ExplainedOpening
import com.vchess.app.chess.OpeningLibrary
import com.vchess.app.ui.components.screenBackground
import com.vchess.app.ui.theme.VColors

private val filters = listOf("All", "1.e4", "1.d4", "Flank", "For White", "For Black")

private fun ExplainedOpening.matches(f: String) = when (f) {
    "1.e4" -> category == "e4"; "1.d4" -> category == "d4"; "Flank" -> category == "flank"
    "For White" -> side == "White"; "For Black" -> side == "Black"; else -> true
}
private fun CatalogLine.matches(f: String) = when (f) {
    "1.e4" -> category == "e4"; "1.d4" -> category == "d4"; "Flank" -> category == "flank"; else -> true
}

/** The Openings tab: hand-written guides plus the full catalogue of named lines, all openable on a study board. */
@Composable
fun OpeningsScreen(open: (String) -> Unit, review: (String) -> Unit = open) {
    val guides = OpeningLibrary.explained
    val catalog = OpeningLibrary.catalog
    val mastered = OpeningLibrary.mastered
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("All") }
    var expanded by rememberSaveable { mutableStateOf("") }
    val q = query.trim()

    val shownGuides = remember(guides, q, filter) {
        guides.filter { it.matches(filter) && (q.isEmpty() || it.name.contains(q, true) || it.eco.equals(q, true)) }
    }
    val families = remember(catalog, filter) {
        catalog.filter { it.matches(filter) }.groupBy { it.family }.toList().sortedBy { it.first }
    }
    val searchHits = remember(catalog, q, filter) {
        if (q.length < 2) emptyList() else catalog.filter { it.matches(filter) && (it.name.contains(q, true) || it.eco.equals(q, true)) }.take(300)
    }

    LazyColumn(Modifier.fillMaxSize().screenBackground().statusBarsPadding(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
        item {
            Text("Openings", color = VColors.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("${guides.size} explained guides · ${"%,d".format(catalog.size)} named lines · Stockfish + AI review",
                color = VColors.TextDim, fontSize = 13.sp)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Search openings or ECO (e.g. Najdorf, C50)") },
                leadingIcon = { Icon(Icons.Filled.Search, null, tint = VColors.TextDim) },
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = VColors.Accent, unfocusedBorderColor = VColors.Outline,
                    focusedTextColor = VColors.Text, unfocusedTextColor = VColors.Text))
            Spacer(Modifier.height(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                filters.forEach { f -> FilterPill(f, f == filter) { filter = f } }
            }
            Spacer(Modifier.height(18.dp))
            RepertoireCard(open, review)
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Explained guides", color = VColors.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (guides.isNotEmpty()) Text("${mastered.count { id -> guides.any { it.id == id } }}/${guides.size} mastered", color = VColors.TextDim, fontSize = 12.sp)
            }
            Spacer(Modifier.height(8.dp))
            if (guides.isEmpty()) Text("Loading…", color = VColors.TextDim)
            else if (shownGuides.isEmpty()) Text("No guide matches. See the explorer below.", color = VColors.TextDim, fontSize = 13.sp)
        }
        items(shownGuides, key = { "g" + it.id }) { g ->
            GuideCard(g, g.id in mastered) { open("g:${g.id}") }
            Spacer(Modifier.height(4.dp))
        }
        item {
            Spacer(Modifier.height(14.dp))
            Text(if (q.length >= 2) "Explorer results" else "Opening explorer", color = VColors.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(if (q.length >= 2) "${searchHits.size}${if (searchHits.size == 300) "+" else ""} named lines match"
                else "Every named line from the Lichess openings database. Open any of them to play through it with Stockfish and the AI coach.",
                color = VColors.TextDim, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
        }
        if (q.length >= 2) {
            items(searchHits, key = { "s" + it.index }) { l -> LineRow(l) { open("c:${l.index}") } }
        } else {
            families.forEach { (fam, lines) ->
                item(key = "f$fam") {
                    val isOpen = expanded == fam
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(10.dp)).background(VColors.Surface)
                        .border(1.dp, VColors.Outline, RoundedCornerShape(10.dp)).clickable { expanded = if (isOpen) "" else fam }
                        .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(fam, color = VColors.Text, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${lines.size} line${if (lines.size == 1) "" else "s"} · ${lines.first().eco}${if (lines.last().eco != lines.first().eco) "–" + lines.maxOf { it.eco } else ""}",
                                color = VColors.TextDim, fontSize = 12.sp)
                        }
                        Icon(if (isOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = VColors.TextDim)
                    }
                }
                if (expanded == fam) items(lines, key = { "l" + it.index }) { l -> LineRow(l, indent = true) { open("c:${l.index}") } }
            }
        }
        item { BottomSpacer() }
    }
}

@Composable
private fun FilterPill(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(if (selected) VColors.AccentSoft else VColors.Surface)
        .border(1.dp, if (selected) VColors.Accent else VColors.Outline, RoundedCornerShape(50))
        .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp)) {
        Text(text, color = if (selected) VColors.Accent else VColors.Text, fontSize = 13.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

/** Lightweight row (no board thumbnail) so the long list scrolls smoothly. */
@Composable
private fun GuideCard(g: ExplainedOpening, mastered: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(VColors.Surface)
        .border(1.dp, VColors.Outline, RoundedCornerShape(10.dp)).clickable(onClick = onClick)
        .padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(g.name, color = VColors.Text, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${g.eco} · for ${g.side} · ${g.level}", color = VColors.TextDim, fontSize = 12.sp)
        }
        if (mastered) Icon(Icons.Filled.CheckCircle, "Mastered", tint = VColors.Good, modifier = Modifier.padding(start = 8.dp).size(18.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = VColors.TextDim, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
internal fun Tag(text: String) {
    Text(text, color = VColors.TextDim, fontSize = 11.sp, modifier = Modifier.clip(RoundedCornerShape(6.dp))
        .background(VColors.SurfaceHi).padding(horizontal = 6.dp, vertical = 2.dp))
}

@Composable
private fun LineRow(l: CatalogLine, indent: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = if (indent) 14.dp else 2.dp, end = 4.dp, top = 9.dp, bottom = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(VColors.Outline))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(if (indent && l.variation.isNotEmpty()) l.variation else l.name, color = VColors.Text, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${l.eco} · ${l.uci.size} plies", color = VColors.TextDim, fontSize = 11.sp)
        }
    }
}

/** "My repertoire": lines saved with the bookmark, reviewed with spaced repetition. */
@Composable
private fun RepertoireCard(open: (String) -> Unit, review: (String) -> Unit) {
    val entries = com.vchess.app.data.Repertoire.entries
    val today = com.vchess.app.data.Repertoire.today()
    val due = entries.filter { it.due <= today }.sortedBy { it.due }
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(VColors.Surface).border(1.dp, if (due.isNotEmpty()) VColors.Accent else VColors.Outline, shape).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("My repertoire", color = VColors.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Text(if (entries.isEmpty()) "Tap the bookmark on any opening to add it here."
                    else "${entries.size} line${if (entries.size == 1) "" else "s"} · ${if (due.isEmpty()) "nothing due today" else "${due.size} due for review"}",
                    color = VColors.TextDim, fontSize = 12.sp)
            }
            if (due.isNotEmpty()) com.vchess.app.ui.components.GlowButton("Review ${due.size}", Modifier.width(120.dp)) { review(due.first().key) }
        }
        if (entries.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            entries.sortedBy { it.due }.take(8).forEach { e ->
                Row(Modifier.fillMaxWidth().clickable { open(e.key) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(e.title, color = VColors.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val d = e.due - today
                        Text("as ${e.side} · box ${e.box}/5 · " + when { d <= 0 -> "due now"; d == 1L -> "due tomorrow"; else -> "due in $d days" },
                            color = if (d <= 0) VColors.Accent else VColors.TextDim, fontSize = 11.sp)
                    }
                    Text("Practise", color = VColors.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { review(e.key) }.padding(6.dp))
                }
            }
        }
    }
}
