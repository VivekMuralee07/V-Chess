package com.vchess.app.analysis

import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.models.beta.messages.MessageCreateParams
import com.vchess.app.chess.StudyLine
import com.vchess.app.engine.Eval
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Engine facts about the position being studied, handed to the coach as ground truth. */
data class OpeningFacts(
    val line: StudyLine,
    val movesSan: List<String>,        // moves played to reach the position (from the start)
    val bookPly: Int,                  // how many of them follow the book line
    val positionName: String?,         // named opening of the current position, if any
    val fen: String,
    val eval: Eval?,
    val depth: Int,
    val topLines: List<Pair<String, Eval>>, // SAN line -> eval (White's view)
    val lineEvals: List<Eval?>,        // eval after each book ply (index 0 = start)
)

/** Plain-language verdict for an evaluation (White's view). */
fun evalVerdict(e: Eval?): String {
    if (e == null) return "Evaluating…"
    e.mate?.let { return if (it > 0) "White mates in $it" else "Black mates in ${-it}" }
    val cp = e.cp ?: 0
    val side = if (cp > 0) "White" else "Black"
    return when (kotlin.math.abs(cp)) {
        in 0..25 -> "Equal position"
        in 26..70 -> "$side is slightly better"
        in 71..180 -> "$side is clearly better"
        else -> "$side is winning"
    }
}

/**
 * AI review for the opening trainer. With a Claude API key it asks Claude for a deep explanation grounded
 * in the Stockfish numbers; otherwise it writes an offline review from the guide and the engine data.
 */
object OpeningCoach {
    private const val SYSTEM_PROMPT = """You are V-Chess Opening Coach, an expert chess trainer. You receive an opening line, the moves played so far, the Stockfish evaluation and the engine's top continuations. Treat the engine numbers and the move list as ground truth; never invent moves that are illegal or not in the data, and never claim an evaluation the data does not show.

Write for a club player studying on a phone. Use these sections, each starting with '## ':
## Big picture: what this opening is about and the ideas behind the moves played so far (3-4 sentences).
## Move by move: 3-6 bullets ('- ') explaining the purpose of the most important moves in the line, using move numbers (e.g. 5...a6).
## This position: what each side wants now, explained with the engine's top moves and the evaluation in plain words.
## Plans for White: 2-3 bullets.
## Plans for Black: 2-3 bullets.
## Pitfalls: 2-3 bullets on typical mistakes or traps in this line.
## Study tip: one sentence on how to practise it.
If the moves have left the book line, say where and whether the deviation is good according to the engine.
Keep it under 500 words. Plain text and '- ' bullets only, no tables."""

    fun numbered(sans: List<String>, startWhite: Boolean = true): String = buildString {
        sans.forEachIndexed { i, s ->
            val white = (i % 2 == 0) == startWhite
            if (white) append("${i / 2 + 1}. ") else if (i == 0) append("1... ")
            append(s).append(' ')
        }
    }.trim()

    fun digest(f: OpeningFacts): String = buildString {
        appendLine("Opening studied: ${f.line.eco} ${f.line.title}")
        f.line.guide?.let { g -> appendLine("Guide summary: ${g.summary}"); if (g.keyIdeas.isNotEmpty()) appendLine("Key ideas: ${g.keyIdeas.joinToString("; ")}") }
        f.line.trapText?.let { appendLine("This is a trap line: $it") }
        val bookSan = f.movesSan.take(f.bookPly)
        appendLine("Moves played: ${numbered(f.movesSan).ifBlank { "(starting position)" }}")
        if (f.bookPly < f.movesSan.size) appendLine("The book line was followed for ${f.bookPly} plies (${numbered(bookSan)}); the rest is a deviation.")
        f.positionName?.let { appendLine("Named opening of the current position (Lichess database): $it") }
        appendLine("FEN: ${f.fen}")
        appendLine("Stockfish 17.1 evaluation (White's view): ${f.eval?.display ?: "n/a"} at depth ${f.depth} (${evalVerdict(f.eval)})")
        if (f.topLines.isNotEmpty()) {
            appendLine("Engine top lines:")
            f.topLines.forEachIndexed { i, (san, e) -> appendLine("${i + 1}. ${e.display}: $san") }
        }
        val evals = f.lineEvals.mapIndexedNotNull { i, e -> e?.let { "after ply $i: ${it.display}" } }
        if (evals.isNotEmpty()) appendLine("Evaluation along the book line: ${evals.joinToString(", ")}")
    }

    suspend fun review(apiKey: String?, f: OpeningFacts): String = withContext(Dispatchers.IO) {
        if (apiKey.isNullOrBlank()) return@withContext offline(f)
        try {
            val client = AnthropicOkHttpClient.builder().apiKey(apiKey.trim()).build()
            val params = MessageCreateParams.builder()
                .model(AiCoach.MODEL)
                .maxTokens(16000L)
                .system(SYSTEM_PROMPT)
                .addBeta("server-side-fallback-2026-07-01")
                .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
                .addUserMessage(digest(f))
                .build()
            val msg = client.beta().messages().create(params)
            val stop = msg.stopReason().map { it.toString() }.orElse("")
            if (stop == "refusal") return@withContext offline(f) + "\n\n(Claude declined this request, so the offline review is shown.)"
            val text = msg.content().mapNotNull { b -> b.text().map { it.text() }.orElse(null) }.joinToString("\n").trim()
            text.ifBlank { offline(f) }
        } catch (e: Exception) {
            offline(f) + "\n\n(Couldn't reach Claude: ${e.message?.take(120)}. Showing the offline review.)"
        }
    }

    /** Review built from the hand-written guide plus the engine data; no network needed. */
    fun offline(f: OpeningFacts): String = buildString {
        val g = f.line.guide
        appendLine("## Big picture")
        appendLine(g?.summary ?: "${f.line.title} (${f.line.eco}). Follow the book moves and use the engine lines below to understand each side's ideas.")
        f.line.trapText?.let { appendLine(); appendLine(it) }
        val notes = f.line.notes
        if (notes != null && f.bookPly > 0) {
            appendLine(); appendLine("## Move by move")
            val idx = (0 until f.bookPly).toList().takeLast(5)
            idx.forEach { i ->
                val n = i / 2 + 1
                val prefix = if (i % 2 == 0) "$n." else "$n..."
                appendLine("- $prefix ${f.movesSan[i]}: ${notes[i]}")
            }
        }
        appendLine(); appendLine("## This position")
        append("Stockfish rates it ${f.eval?.display ?: "…"} (${evalVerdict(f.eval).lowercase()})")
        if (f.depth > 0) append(" at depth ${f.depth}")
        appendLine(".")
        f.positionName?.let { appendLine("This position is known as $it.") }
        if (f.bookPly < f.movesSan.size) {
            val n = f.bookPly / 2 + 1
            appendLine("You left the book line at move $n with ${f.movesSan[f.bookPly]}.")
        }
        f.topLines.take(3).forEach { (san, e) -> appendLine("- ${e.display}: $san") }
        g?.let {
            if (it.whitePlans.isNotEmpty()) { appendLine(); appendLine("## Plans for White"); it.whitePlans.forEach { p -> appendLine("- $p") } }
            if (it.blackPlans.isNotEmpty()) { appendLine(); appendLine("## Plans for Black"); it.blackPlans.forEach { p -> appendLine("- $p") } }
            if (it.mistakes.isNotEmpty()) { appendLine(); appendLine("## Pitfalls"); it.mistakes.forEach { p -> appendLine("- $p") } }
        }
        appendLine(); appendLine("## Study tip")
        appendLine("Play the line in Practice mode from both sides until you can do it without mistakes, then try the engine's alternatives in Study mode.")
        appendLine()
        append("Tip: add a Claude API key in Settings for an in-depth AI review of any position.")
    }
}
