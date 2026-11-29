package com.vchess.app.analysis

import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.models.beta.messages.MessageCreateParams
import com.vchess.app.chess.label
import io.github.alluhemanth.chess.core.piece.PieceColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Natural-language game review. With a Claude API key (Settings) it asks Claude to coach
 * the player using the engine review as ground truth; otherwise it writes an offline
 * summary from the engine data alone.
 */
object AiCoach {
    const val MODEL = "claude-opus-5-5"

    private const val SYSTEM_PROMPT = """You are V-Chess Coach, a warm, insightful chess coach. You receive a finished game (PGN) plus an engine review that classifies each move. Treat the engine numbers as ground truth; never invent moves that are not in the data.

Write for a club-level player on a phone screen. Use these sections, each starting with '## ':
## Overview — 2-3 sentences on how the game went and the decisive factor.
## Opening — name the opening if you recognise it and give one concrete tip.
## Key Moments — 3-5 bullets ('- '), each naming the move (e.g. 14...Nxe4?), what went wrong or right, and the better idea.
## Lessons — 3 short, actionable bullets for the player.
## Next Steps — one sentence recommending what to practise (tactics theme, endgame type, etc.).
Keep it under 450 words. Plain text and '- ' bullets only, no tables."""

    fun buildGameDigest(review: GameReview, pgn: String, playerColor: PieceColor?): String = buildString {
        appendLine("PGN:"); appendLine(pgn); appendLine()
        playerColor?.let { appendLine("The player being coached played ${it.label()}.") }
        com.vchess.app.chess.OpeningBook.forGame(review.moves.firstOrNull()?.ply?.fenBefore ?: "", review.moves.take(40).map { it.ply.fenAfter })
            ?.let { appendLine("Opening (from the Lichess opening database): ${it.display}") }
        appendLine("White accuracy: %.1f%%, Black accuracy: %.1f%%".format(review.white.accuracy, review.black.accuracy))
        appendLine("Move review (eval from White's view, win% loss for mover):")
        review.moves.forEach { m ->
            val n = m.index / 2 + 1
            val prefix = if (m.ply.moved.color == PieceColor.WHITE) "$n." else "$n..."
            append("$prefix ${m.ply.san} [${m.classification.label}] eval ${m.evalBefore.display} -> ${m.evalAfter.display}")
            if (m.classification.ordinal >= MoveClass.INACCURACY.ordinal && m.bestMoveSan != null) append(" (best was ${m.bestMoveSan})")
            appendLine()
        }
    }

    suspend fun coach(apiKey: String?, review: GameReview, pgn: String, playerColor: PieceColor?): String =
        withContext(Dispatchers.IO) {
            if (apiKey.isNullOrBlank()) return@withContext offlineSummary(review, playerColor)
            try {
                val client = AnthropicOkHttpClient.builder().apiKey(apiKey.trim()).build()
                val params = MessageCreateParams.builder()
                    .model(MODEL)
                    .maxTokens(16000L)
                    .system(SYSTEM_PROMPT)
                    // Server-side fallback if the request is declined by a safety classifier.
                    .addBeta("server-side-fallback-2026-07-01")
                    .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
                    .addUserMessage(buildGameDigest(review, pgn, playerColor))
                    .build()
                val msg = client.beta().messages().create(params)
                val stop = msg.stopReason().map { it.toString() }.orElse("")
                if (stop == "refusal") return@withContext offlineSummary(review, playerColor) +
                    "\n\n(Claude declined this request, so the offline review is shown.)"
                val text = msg.content().mapNotNull { b -> b.text().map { it.text() }.orElse(null) }.joinToString("\n").trim()
                text.ifBlank { offlineSummary(review, playerColor) }
            } catch (e: Exception) {
                offlineSummary(review, playerColor) + "\n\n(Couldn't reach Claude: ${e.message?.take(120)}. Showing the offline review.)"
            }
        }

    fun offlineSummary(review: GameReview, playerColor: PieceColor?): String = buildString {
        val w = review.white; val b = review.black
        appendLine("## Overview")
        val better = if (w.accuracy >= b.accuracy) "White" else "Black"
        appendLine("White played with %.0f%% accuracy and Black with %.0f%%. $better was the more precise side overall."
            .format(w.accuracy, b.accuracy))
        val swings = review.moves.sortedByDescending { it.winLoss }.take(4).filter { it.winLoss >= 8 }
        appendLine()
        appendLine("## Key Moments")
        if (swings.isEmpty()) appendLine("- A clean game with no major swings — well played by both sides.")
        swings.sortedBy { it.index }.forEach { m ->
            val n = m.index / 2 + 1
            val prefix = if (m.ply.moved.color == PieceColor.WHITE) "$n." else "$n..."
            append("- $prefix ${m.ply.san} was a ${m.classification.label.lowercase()} (eval ${m.evalBefore.display} → ${m.evalAfter.display}).")
            m.bestMoveSan?.let { append(" Stronger was $it.") }
            appendLine()
        }
        review.moves.filter { it.classification == MoveClass.BRILLIANT || it.classification == MoveClass.GREAT }.take(2).forEach { m ->
            val n = m.index / 2 + 1
            val prefix = if (m.ply.moved.color == PieceColor.WHITE) "$n." else "$n..."
            appendLine("- $prefix ${m.ply.san} was ${m.classification.label.lowercase()} — the kind of move that wins games!")
        }
        appendLine()
        appendLine("## Lessons")
        val me = playerColor ?: PieceColor.WHITE
        val mine = if (me == PieceColor.WHITE) w else b
        val blunders = mine.counts[MoveClass.BLUNDER] ?: 0
        val mistakes = mine.counts[MoveClass.MISTAKE] ?: 0
        if (blunders > 0) appendLine("- You made $blunders blunder(s). Before every move, check what your opponent's captures and checks would be.")
        if (mistakes > 0) appendLine("- $mistakes mistake(s): slow down in sharp positions and compare two candidate moves.")
        appendLine("- Develop pieces quickly, castle early and connect your rooks.")
        appendLine("- In winning positions, trade pieces (not pawns) to simplify.")
        appendLine()
        appendLine("## Next Steps")
        appendLine(if (blunders + mistakes > 2) "Solve 10 tactics puzzles a day in the Puzzles section to sharpen your calculation."
            else "Great consistency! Try a stronger engine level next.")
        appendLine()
        append("Tip: add a Claude API key in Settings for an in-depth AI coaching review.")
    }
}
