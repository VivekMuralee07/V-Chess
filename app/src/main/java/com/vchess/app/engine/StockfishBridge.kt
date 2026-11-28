package com.vchess.app.engine

/** JNI entry points implemented in src/main/cpp/bridge.cpp (adapted from BenjyRead/JNI-Stockfish). */
object StockfishBridge {
    val available: Boolean = try {
        System.loadLibrary("stockfishjni"); true
    } catch (_: Throwable) { false }

    external fun nativeStart(): Boolean
    external fun nativeSend(cmd: String)
    /** Blocks until the engine prints a line; null when the stream closes. */
    external fun nativeReadLine(): String?
}
