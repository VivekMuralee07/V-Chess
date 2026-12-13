package com.vchess.app.engine

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Stockfish's NNUE networks (~78 MB) are downloaded on first launch instead of shipping inside the APK.
 * Each file name carries the first 12 hex digits of its SHA-256, which is checked after download.
 */
object EngineNets {
    const val BIG = "nn-1c0000000000.nnue"
    const val SMALL = "nn-37f18f62d772.nnue"
    private val names = listOf(SMALL, BIG)
    private val sizes = mapOf(BIG to 74_874_478L, SMALL to 3_519_630L)
    private fun mirrors(name: String) = listOf(
        "https://tests.stockfishchess.org/api/nn/$name",
        "https://github.com/official-stockfish/networks/raw/master/$name",
        "https://raw.githubusercontent.com/BenjyRead/JNI-Stockfish/main/sample-nnue/$name",
    )

    sealed interface State {
        data object Ready : State
        data object Missing : State
        data class Downloading(val progress: Float) : State
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Missing)
    val state: StateFlow<State> = _state
    private var dir: File? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http by lazy { OkHttpClient.Builder().readTimeout(60, TimeUnit.SECONDS).build() }

    fun file(name: String): File? = dir?.let { File(it, name) }
    val isReady: Boolean get() = _state.value == State.Ready

    /** Checks what is on disk (fast: size only) and starts the download if anything is missing. */
    fun init(context: Context, autoDownload: Boolean = true) {
        dir = context.filesDir
        if (names.all { present(it) }) _state.value = State.Ready
        else if (autoDownload) download()
    }

    private fun present(name: String) = file(name)?.let { it.exists() && it.length() == sizes[name] } == true

    fun download() {
        val s = _state.value
        if (s is State.Downloading || s == State.Ready || dir == null) return
        _state.value = State.Downloading(0f)
        scope.launch {
            val total = names.filterNot { present(it) }.sumOf { sizes[it] ?: 0L }.coerceAtLeast(1L)
            var done = 0L
            for (name in names) {
                if (present(name)) continue
                val ok = mirrors(name).any { url -> fetch(url, name) { n -> _state.value = State.Downloading(((done + n).toFloat() / total).coerceIn(0f, 1f)) } }
                if (!ok) { _state.value = State.Failed("Couldn't download the Stockfish engine. Check your connection and try again."); return@launch }
                done += sizes[name] ?: 0L
            }
            _state.value = State.Ready
        }
    }

    private fun fetch(url: String, name: String, progress: (Long) -> Unit): Boolean {
        val target = file(name) ?: return false
        val part = File(target.parentFile, "$name.part")
        return try {
            http.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) return false
                val body = r.body ?: return false
                val md = MessageDigest.getInstance("SHA-256")
                var n = 0L; var last = 0L
                body.byteStream().use { input -> part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val k = input.read(buf); if (k < 0) break
                        out.write(buf, 0, k); md.update(buf, 0, k); n += k
                        if (n - last > 512 * 1024) { last = n; progress(n) }
                    }
                } }
                val hex = md.digest().joinToString("") { "%02x".format(it) }
                if (!hex.startsWith(name.removePrefix("nn-").removeSuffix(".nnue"))) { part.delete(); return false }
                target.delete(); part.renameTo(target)
            }
        } catch (_: Exception) { part.delete(); false }
    }
}
