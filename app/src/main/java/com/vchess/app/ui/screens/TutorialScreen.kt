package com.vchess.app.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vchess.app.chess.ChessModel
import com.vchess.app.chess.START_FEN
import com.vchess.app.chess.sqFromName
import com.vchess.app.chess.sqIndex
import com.vchess.app.data.Prefs
import com.vchess.app.ui.board.BoardArrow
import com.vchess.app.ui.board.BoardThemes
import com.vchess.app.ui.board.ChessBoard
import com.vchess.app.ui.board.PieceThemes
import com.vchess.app.ui.board.SquareMark
import com.vchess.app.ui.components.GlassCard
import com.vchess.app.ui.components.GlowButton
import com.vchess.app.ui.components.PieceIcon
import com.vchess.app.ui.theme.VColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

internal data class Lesson(
    val title: String,
    val icon: String,
    val body: List<String>,
    val fen: String,
    val showMovesFrom: List<String> = emptyList(),   // squares whose legal moves are drawn as dots
    val demo: List<String> = emptyList(),            // UCI moves played in a loop
    val marks: List<Pair<String, Color>> = emptyList(),
    val arrows: List<Pair<String, String>> = emptyList(),
)

private val GOLD_MARK = Color(0x66E9B949)
private val RED_MARK = Color(0x66FF4040)
private val GREEN_MARK = Color(0x667FD36E)

internal val lessons = listOf(
    Lesson("Welcome to Chess", "wK", listOf(
        "Chess is played by two players — White and Black — on a board of 64 squares. White always moves first, then players alternate.",
        "Columns are called files (a–h) and rows are ranks (1–8). Every square has a name, like e4.",
        "Set-up tip: each player has a light square in the right-hand corner (\"light on right\"), and the queen starts on her own colour.",
        "Goal: checkmate the enemy king — attack it so it cannot escape."),
        START_FEN, marks = listOf("h1" to GOLD_MARK, "a8" to GOLD_MARK, "d1" to GREEN_MARK, "d8" to GREEN_MARK)),
    Lesson("The King", "wK", listOf(
        "The king moves one square in any direction — forward, backward, sideways or diagonally.",
        "The king can never move into check (a square attacked by an enemy piece).",
        "Protect your king at all costs: if it is checkmated, the game is lost. It is worth nothing in material — it is priceless."),
        "7k/8/8/8/3K4/8/8/8 w - - 0 1", showMovesFrom = listOf("d4")),
    Lesson("The Queen", "wQ", listOf(
        "The queen is the most powerful piece. She moves any number of squares in a straight line: along ranks, files or diagonals.",
        "She cannot jump over pieces. Value: about 9 pawns.",
        "Don't bring her out too early — she can be chased around by smaller pieces."),
        "7k/8/8/8/3Q4/8/8/K7 w - - 0 1", showMovesFrom = listOf("d4")),
    Lesson("The Rook", "wR", listOf(
        "The rook moves any number of squares along a rank or a file — never diagonally.",
        "Rooks are strongest on open files and on the 7th rank. Value: about 5 pawns.",
        "Two rooks working together can checkmate a lone king easily."),
        "7k/8/8/8/3R4/8/8/K7 w - - 0 1", showMovesFrom = listOf("d4")),
    Lesson("The Bishop", "wB", listOf(
        "The bishop moves any number of squares diagonally. It always stays on squares of its starting colour.",
        "Each side has a light-squared and a dark-squared bishop. The pair of bishops is a powerful advantage. Value: about 3 pawns."),
        "7k/8/8/8/3B4/8/8/K7 w - - 0 1", showMovesFrom = listOf("d4")),
    Lesson("The Knight", "wN", listOf(
        "The knight moves in an \"L\": two squares in one direction, then one square to the side.",
        "It is the only piece that can jump over other pieces — watch the knight hop out over the pawns!",
        "Knights love central outposts. Value: about 3 pawns."),
        START_FEN, showMovesFrom = listOf("g1"), demo = listOf("g1f3", "b8c6", "f3e5", "c6e5")),
    Lesson("The Pawn", "wP", listOf(
        "Pawns move straight forward one square. On its first move a pawn may advance two squares.",
        "Pawns capture diagonally forward, one square. They can never move backwards.",
        "A pawn blocked by a piece directly in front of it cannot move forward."),
        "7k/8/8/3p4/4P3/8/2P5/K7 w - - 0 1", showMovesFrom = listOf("c2", "e4"), demo = listOf("c2c4", "h8g8", "e4d5")),
    Lesson("Castling", "wR", listOf(
        "Castling is a special king move that tucks the king into safety and activates a rook — the only time two pieces move at once.",
        "The king moves two squares towards a rook, and the rook jumps to the square the king crossed.",
        "Allowed only if: neither piece has moved, no pieces stand between them, the king is not in check, and the king does not pass through or land on an attacked square.",
        "Kingside castling is written O-O, queenside O-O-O."),
        "r3k2r/pppppppp/8/8/8/8/PPPPPPPP/R3K2R w KQkq - 0 1", demo = listOf("e1g1", "e8c8")),
    Lesson("En Passant", "bP", listOf(
        "\"In passing\": if a pawn advances two squares and lands right beside an enemy pawn, that enemy pawn may capture it as if it had moved only one square.",
        "The capture must be made immediately on the very next move, or the right is lost.",
        "Watch: Black plays d7–d5, and White's pawn on e5 captures en passant on d6."),
        "k7/3p4/8/4P3/8/8/8/K7 b - - 0 1", demo = listOf("d7d5", "e5d6")),
    Lesson("Promotion", "wQ", listOf(
        "When a pawn reaches the far end of the board it is promoted — exchanged for a queen, rook, bishop or knight of the same colour.",
        "Almost always you choose a queen, so you can have more than one queen on the board!",
        "Choosing a knight or rook instead is called under-promotion — sometimes needed to avoid stalemate or to give check."),
        "k7/4P3/8/8/8/8/8/K7 w - - 0 1", demo = listOf("e7e8q")),
    Lesson("Check & Checkmate", "bK", listOf(
        "Check: the king is attacked. You must get out of check at once by moving the king, blocking, or capturing the attacker.",
        "Checkmate: the king is in check and there is no way out. The game ends immediately.",
        "Watch the classic back-rank mate: Black's own pawns trap the king, and the rook delivers mate on a8."),
        "6k1/5ppp/8/8/8/8/5PPP/R5K1 w - - 0 1", demo = listOf("a1a8"), arrows = listOf("a1" to "a8")),
    Lesson("Draws", "wB", listOf(
        "Stalemate: the player to move has no legal move but is NOT in check. The game is a draw — here Black's king has no safe squares.",
        "Threefold repetition: the same position occurs three times.",
        "50-move rule: 50 moves by each side with no capture and no pawn move.",
        "Insufficient material: e.g. king vs king, or king and bishop vs king.",
        "Players may also agree to a draw. In timed games, if your flag falls but your opponent cannot possibly mate, it's a draw."),
        "7k/5Q2/6K1/8/8/8/8/8 b - - 0 1", marks = listOf("h8" to RED_MARK, "g8" to RED_MARK, "h7" to RED_MARK, "g7" to RED_MARK)),
    Lesson("Time Controls", "wK", listOf(
        "Each player has a clock. After your move, your clock stops and your opponent's starts. If your time runs out, you lose (unless the opponent can't mate).",
        "Increment (e.g. 3+2): the first number is minutes per player, the second is seconds added after every move you make.",
        "🚀 Bullet — under 3 minutes (1+0, 2+1). ⚡ Blitz — 3 to 8 minutes (3+2, 5+3). ⏱ Rapid — 10 to 25 minutes (10+5, 15+10). 🏛 Classical — 30 minutes or more (30+20, 60+30).",
        "V-Chess classifies games by estimated duration: base time + 40 × increment."),
        START_FEN),
    Lesson("Winning Tips", "bQ", listOf(
        "1. Control the centre (e4, d4, e5, d5) with pawns and pieces.",
        "2. Develop knights and bishops early; don't move the same piece twice in the opening.",
        "3. Castle early to keep your king safe and connect your rooks.",
        "4. Before every move, ask: what is my opponent threatening? Look for checks, captures and threats.",
        "5. Count material: Pawn 1, Knight 3, Bishop 3, Rook 5, Queen 9.",
        "6. After the game, use Review & Analyze to learn from your mistakes!"),
        "r1bqkb1r/pppp1ppp/2n2n2/4p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4",
        arrows = listOf("e1" to "g1"), marks = listOf("e4" to GREEN_MARK, "d4" to GREEN_MARK, "e5" to GREEN_MARK, "d5" to GREEN_MARK)),
)

@Composable
fun TutorialScreen(onBack: () -> Unit) {
    val pager = rememberPagerState { lessons.size }
    val scope = rememberCoroutineScope()
    ScreenScaffold("How to Play", onBack, scroll = false) {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.Center) {
            repeat(lessons.size) { i ->
                val w by animateDpAsState(if (i == pager.currentPage) 22.dp else 7.dp, label = "dot")
                Box(Modifier.padding(2.dp).height(7.dp).width(w).clip(CircleShape)
                    .background(if (i == pager.currentPage) VColors.Gold else Color(0x44FFFFFF)))
            }
        }
        HorizontalPager(pager, Modifier.weight(1f)) { page ->
            val offset = (pager.currentPage - page + pager.currentPageOffsetFraction).absoluteValue
            Box(Modifier.graphicsLayer {
                alpha = 1f - offset.coerceIn(0f, 1f) * 0.5f
                val s = 1f - offset.coerceIn(0f, 1f) * 0.12f
                scaleX = s; scaleY = s; rotationY = (pager.currentPage - page + pager.currentPageOffsetFraction) * -12f
            }) { LessonPage(lessons[page], page == pager.currentPage) }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (pager.currentPage > 0) GlowButton("‹ Back", Modifier.weight(1f), brush = androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0x44FFFFFF), Color(0x22FFFFFF))),
                textColor = VColors.Text) { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }
            GlowButton(if (pager.currentPage == lessons.lastIndex) "Start Playing!" else "Next ›", Modifier.weight(1f)) {
                if (pager.currentPage == lessons.lastIndex) onBack() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
            }
        }
    }
}

@Composable
private fun LessonPage(lesson: Lesson, active: Boolean) {
    val settings by Prefs.settings.collectAsState()
    val model = remember(lesson) { ChessModel(lesson.fen) }
    var version by remember { mutableIntStateOf(0) }
    LaunchedEffect(lesson, active) {
        if (!active || lesson.demo.isEmpty()) return@LaunchedEffect
        while (true) {
            delay(1400)
            for (m in lesson.demo) { model.play(m); version++; delay(1300) }
            delay(1600)
            while (model.undo() != null) {}
            version++
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).animateContentSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(VColors.goldBrush), contentAlignment = Alignment.Center) {
                PieceIcon(lesson.icon, 42.dp, themeId = "classic")
            }
            Spacer(Modifier.width(12.dp))
            Text(lesson.title, style = MaterialTheme.typography.headlineMedium, color = VColors.Text)
        }
        Spacer(Modifier.height(12.dp))
        version
        val targets = if (model.plies.isEmpty()) lesson.showMovesFrom.flatMap { sq -> model.legalTargets(sqFromName(sq)).map { sqIndex(it.to) } }.distinct() else emptyList()
        val last = model.lastPly
        ChessBoard(
            pieces = model.pieces(), boardTheme = BoardThemes.of(settings.boardTheme), pieceTheme = PieceThemes.of(settings.pieceTheme),
            legalTargets = targets,
            selected = if (model.plies.isEmpty()) lesson.showMovesFrom.firstOrNull()?.let { sqFromName(it) } else null,
            lastMove = last?.let { sqIndex(it.move.from) to sqIndex(it.move.to) },
            checkSquare = if (last?.isCheck == true) model.kingIndex(model.sideToMove) else null,
            marks = if (model.plies.isEmpty()) lesson.marks.map { SquareMark(sqFromName(it.first), it.second) } else emptyList(),
            arrows = if (model.plies.isEmpty()) lesson.arrows.map { BoardArrow(sqFromName(it.first), sqFromName(it.second), Color(0xCCE9B949)) } else emptyList(),
            animMs = 450, interactive = false,
        )
        Spacer(Modifier.height(12.dp))
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                lesson.body.forEach { Text(it, color = VColors.Text, style = MaterialTheme.typography.bodyLarge) }
                if (lesson.demo.isNotEmpty()) Text("▶ Animated demo plays on the board above", color = VColors.Teal, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}
