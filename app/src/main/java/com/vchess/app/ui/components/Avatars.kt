package com.vchess.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.data.Prefs
import com.vchess.app.engine.Difficulty
import com.vchess.app.ui.theme.VColors

/** A computer opponent's character: name, one-line personality and colours. */
data class BotPersona(val level: Int, val name: String, val title: String, val tagline: String,
                      val emblem: String, val top: Color, val bottom: Color)

object BotPersonas {
    val all = listOf(
        BotPersona(1, "Pip", "Novice", "Just learned how the horsey moves. Be gentle!", "🐣", Color(0xFFFFD66B), Color(0xFFF2A93B)),
        BotPersona(2, "Sprout", "Beginner", "Knows the rules, still trusts every trade.", "🌱", Color(0xFF8BE28B), Color(0xFF2FA24E)),
        BotPersona(3, "Mocha", "Casual", "Plays over coffee. Sometimes forgets a piece.", "☕", Color(0xFFD7A57A), Color(0xFF8A5A3A)),
        BotPersona(4, "Rook E.", "Club Player", "Thursday-night club regular. Loves open files.", "♜", Color(0xFF8FB3FF), Color(0xFF3F6FD8)),
        BotPersona(5, "Vega", "Intermediate", "Calculates three moves deep and hunts forks.", "🎯", Color(0xFF7FE0D0), Color(0xFF1E9C8A)),
        BotPersona(6, "Blade", "Advanced", "Sharp, tactical and happy to sacrifice.", "⚔", Color(0xFFFF9C8A), Color(0xFFD9473A)),
        BotPersona(7, "Ember", "Expert", "Relentless pressure. Punishes loose pieces.", "🔥", Color(0xFFFFB061), Color(0xFFE2581F)),
        BotPersona(8, "Sage", "Master", "Positional mastery. Wins the endgame you thought was drawn.", "🧠", Color(0xFFC6A8FF), Color(0xFF7A4FE0)),
        BotPersona(9, "Regina", "Grandmaster", "Grandmaster strength. Every move has a plan.", "👑", Color(0xFFFFE08A), Color(0xFFC9932A)),
        BotPersona(10, "Stockfish", "Max", "Full-strength Stockfish 17.1. Good luck.", "🐟", Color(0xFF7CC8FF), Color(0xFF1E5FA8)),
    )
    fun of(level: Int) = all.firstOrNull { it.level == level } ?: all[4]
    fun displayName(level: Int) = of(level).let { "${it.name} · ${Difficulty.of(level).elo}" }
}

/** Circular bot avatar: gradient disc, emblem, and a level badge ring. */
@Composable
fun BotAvatar(level: Int, size: Dp, modifier: Modifier = Modifier, showLevel: Boolean = true) {
    val p = BotPersonas.of(level)
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            drawCircle(Brush.linearGradient(listOf(p.top, p.bottom), Offset.Zero, Offset(this.size.width, this.size.height)))
            drawCircle(Color.White.copy(alpha = 0.25f), radius = this.size.minDimension / 2 - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
        }
        Text(p.emblem, fontSize = (size.value * 0.46f).sp)
        if (showLevel && size >= 40.dp) Box(
            Modifier.align(Alignment.BottomEnd).size(size * 0.36f).clip(CircleShape).background(VColors.Surface)
                .border(1.5.dp, p.bottom, CircleShape), contentAlignment = Alignment.Center,
        ) { Text("$level", fontSize = (size.value * 0.17f).sp, fontWeight = FontWeight.Black, color = VColors.Text) }
    }
}

/** Avatar choices for the player profile. */
object PlayerAvatars {
    val emblems = listOf("♞", "♛", "♜", "♝", "♚", "♟", "🦁", "🦊", "🐺", "🦉", "🐉", "🚀", "⚡", "🎯", "😎", "🤖")
    val colors = listOf(
        Color(0xFF4C8DFF) to Color(0xFF2A55C9), Color(0xFF2FBF71) to Color(0xFF168A4E), Color(0xFFF2A93B) to Color(0xFFC77700),
        Color(0xFFEF5350) to Color(0xFFB0272A), Color(0xFFA78BFA) to Color(0xFF6D4BD8), Color(0xFF38BDF8) to Color(0xFF0B7FB0),
        Color(0xFFF472B6) to Color(0xFFC0297D), Color(0xFF94A3B8) to Color(0xFF4B5563),
    )
}

@Composable
fun PlayerAvatar(size: Dp, modifier: Modifier = Modifier, emblem: String? = null, colorIndex: Int? = null) {
    val s by Prefs.settings.collectAsState()
    val (top, bottom) = PlayerAvatars.colors[(colorIndex ?: s.avatarColor).coerceIn(0, PlayerAvatars.colors.lastIndex)]
    Box(modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(top, bottom))), contentAlignment = Alignment.Center) {
        Text(emblem ?: s.avatarEmoji, fontSize = (size.value * 0.46f).sp, color = Color.White)
    }
}

/** Generic avatar with an initial (online opponents). */
@Composable
fun InitialAvatar(name: String, size: Dp, modifier: Modifier = Modifier) {
    val idx = (name.hashCode() and 0x7fffffff) % PlayerAvatars.colors.size
    val (top, bottom) = PlayerAvatars.colors[idx]
    Box(modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(top, bottom))), contentAlignment = Alignment.Center) {
        Text(name.firstOrNull()?.uppercase() ?: "?", fontSize = (size.value * 0.45f).sp, fontWeight = FontWeight.Bold, color = Color.White)
    }
}
