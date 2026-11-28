package com.vchess.app.engine

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.random.Random

/**
 * UCI client for the embedded Stockfish 17.1 (JNI). All searches are serialized through
 * a mutex; each request syncs with "isready"/"readyok" so stale output from a cancelled
 * search is never mistaken for the current answer.
 */
class StockfishEngine private constructor(private val context: Context) : ChessEngine {
    override val displayName = "Stockfish 17.1"
    override val isNative = true

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lines = Channel<String>(Channel.UNLIMITED)
    private val mutex = Mutex()
    private var ready = false
    private var currentOptions = mutableMapOf<String, String>()

    private fun send(cmd: String) { StockfishBridge.nativeSend(cmd) }

    private suspend fun readUntil(timeoutMs: Long = 60_000, predicate: (String) -> Boolean): String? =
        withTimeoutOrNull(timeoutMs) {
            while (true) {
                val l = lines.receive()
                if (predicate(l)) return@withTimeoutOrNull l
            }
            @Suppress("UNREACHABLE_CODE") null
        }

    private suspend fun start(): Boolean {
        if (ready) return true
        val big = copyAsset("nnue/nn-1c0000000000.nnue") ?: return false
        val small = copyAsset("nnue/nn-37f18f62d772.nnue") ?: return false
        if (!StockfishBridge.nativeStart()) return false
        scope.launch {
            while (true) {
                val l = StockfishBridge.nativeReadLine() ?: break
                lines.send(l)
            }
        }
        send("uci")
        readUntil(15_000) { it == "uciok" } ?: return false
        send("setoption name EvalFile value ${big.absolutePath}")
        send("setoption name EvalFileSmall value ${small.absolutePath}")
        val threads = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 4)
        send("setoption name Threads value $threads")
        send("setoption name Hash value 64")
        sync()
        ready = true
        return true
    }

    private suspend fun sync() {
        send("isready")
        readUntil(30_000) { it == "readyok" }
    }

    private fun setOption(name: String, value: String) {
        if (currentOptions[name] == value) return
        currentOptions[name] = value
        send("setoption name $name value $value")
    }

    private fun copyAsset(path: String): File? = try {
        val out = File(context.filesDir, path.substringAfterLast('/'))
        if (!out.exists() || out.length() == 0L) {
            context.assets.open(path).use { input -> out.outputStream().use { input.copyTo(it) } }
        }
        out
    } catch (e: Exception) {
        Log.e("Stockfish", "Missing asset $path", e); null
    }

    // All engine work (75 MB NNUE copy, blocking JNI pipe I/O) runs on Dispatchers.IO so the
    // caller's thread — usually the UI thread via viewModelScope — is never blocked.
    override suspend fun newGame() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!start()) return@withLock
            send("ucinewgame"); sync()
        }
    }

    private suspend fun search(fen: String, go: String, multiPv: Int): SearchResult {
        setOption("MultiPV", multiPv.toString())
        send("position fen $fen")
        sync()
        send(go)
        val byPv = sortedMapOf<Int, EngineLine>()
        var best: String? = null
        try {
            while (true) {
                val l = readUntil(120_000) { true } ?: break
                if (l.startsWith("info") && l.contains(" pv ")) {
                    parseInfo(fen, l)?.let { (idx, line) -> byPv[idx] = line }
                } else if (l.startsWith("bestmove")) {
                    best = l.split(" ").getOrNull(1)?.takeIf { it != "(none)" }
                    break
                }
            }
        } finally {
            if (best == null) send("stop")
        }
        return SearchResult(best, byPv.values.toList())
    }

    private fun parseInfo(fen: String, l: String): Pair<Int, EngineLine>? {
        val t = l.split(" ")
        var depth = 0; var multipv = 1; var cp: Int? = null; var mate: Int? = null
        var i = 0
        var pv = emptyList<String>()
        while (i < t.size) {
            when (t[i]) {
                "depth" -> depth = t.getOrNull(i + 1)?.toIntOrNull() ?: 0
                "multipv" -> multipv = t.getOrNull(i + 1)?.toIntOrNull() ?: 1
                "score" -> {
                    when (t.getOrNull(i + 1)) {
                        "cp" -> cp = t.getOrNull(i + 2)?.toIntOrNull()
                        "mate" -> mate = t.getOrNull(i + 2)?.toIntOrNull()
                    }
                }
                "pv" -> { pv = t.subList(i + 1, t.size); i = t.size }
            }
            i++
        }
        if (l.contains("lowerbound") || l.contains("upperbound")) return null
        return multipv to EngineLine(povWhite(fen, cp, mate), pv, depth)
    }

    override suspend fun bestMove(fen: String, level: Difficulty, clock: EngineClock?): SearchResult = withContext(Dispatchers.IO) { mutex.withLock {
        if (!start()) return@withLock SearchResult(null, emptyList())
        if (level.limitElo > 0) {
            setOption("UCI_LimitStrength", "true"); setOption("UCI_Elo", level.limitElo.toString())
            setOption("Skill Level", "20")
        } else {
            setOption("UCI_LimitStrength", "false"); setOption("Skill Level", level.skill.toString())
        }
        val go = buildString {
            append("go")
            if (level.depth > 0) append(" depth ${level.depth}")
            else {
                var mt = level.movetimeMs
                if (clock != null) {
                    val mine = if (sideOf(fen) == io.github.alluhemanth.chess.core.piece.PieceColor.WHITE) clock.whiteMs else clock.blackMs
                    mt = mt.coerceAtMost((mine / 30 + clock.incMs / 2).coerceAtLeast(60))
                }
                append(" movetime $mt")
            }
        }
        val res = search(fen, go, level.multiPv)
        humanize(fen, res, level)
    } }

    override suspend fun analyse(fen: String, depth: Int, multiPv: Int, movetimeMs: Long): SearchResult = withContext(Dispatchers.IO) { mutex.withLock {
        if (!start()) return@withLock SearchResult(null, emptyList())
        setOption("UCI_LimitStrength", "false"); setOption("Skill Level", "20")
        val go = if (movetimeMs > 0) "go depth $depth movetime $movetimeMs" else "go depth $depth"
        search(fen, go, multiPv)
    } }

    companion object {
        @Volatile private var instance: StockfishEngine? = null
        fun get(context: Context): StockfishEngine =
            instance ?: synchronized(this) { instance ?: StockfishEngine(context.applicationContext).also { instance = it } }

        /** For weak levels, choose among the MultiPV candidates within a centipawn budget. */
        internal fun humanize(fen: String, res: SearchResult, level: Difficulty): SearchResult {
            if (level.multiPv <= 1 || res.lines.size <= 1) return res
            val white = sideOf(fen) == io.github.alluhemanth.chess.core.piece.PieceColor.WHITE
            val best = res.lines.first().eval.score
            val candidates = res.lines.filter {
                val loss = if (white) best - it.eval.score else it.eval.score - best
                loss <= level.maxLossCp && it.pv.isNotEmpty()
            }
            if (candidates.size <= 1 || Random.nextDouble() > level.blunderChance + 0.35) return res
            val pick = candidates.random()
            return SearchResult(pick.pv.first(), listOf(pick) + res.lines.filter { it !== pick })
        }
    }
}
