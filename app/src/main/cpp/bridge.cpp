// JNI bridge for Stockfish — adapted from BenjyRead/JNI-Stockfish (GPL-3.0).
// Stockfish's UCI loop reads std::cin / writes std::cout, so both are redirected
// to pipes. Kotlin writes commands into one pipe and reads engine output from the other.
#include <jni.h>
#include <unistd.h>
#include <cstdio>
#include <cstring>
#include <string>
#include <thread>
#include <atomic>

#include "stockfish/bitboard.h"
#include "stockfish/misc.h"
#include "stockfish/position.h"
#include "stockfish/tune.h"
#include "stockfish/types.h"
#include "stockfish/uci.h"

static int input_pipe[2];
static int output_pipe[2];
static FILE *engine_in = nullptr;   // we write UCI commands here
static FILE *engine_out = nullptr;  // we read engine output here
static std::atomic<bool> started{false};

static void stockfish_main() {
    using namespace Stockfish;
    const char *argv[] = {"stockfish"};
    Bitboards::init();
    Position::init();
    UCIEngine uci(1, const_cast<char **>(argv));
    Tune::init(uci.engine_options());
    uci.loop();
}

#define JNI_FN(name) Java_com_vchess_app_engine_StockfishBridge_##name

extern "C" JNIEXPORT jboolean JNICALL JNI_FN(nativeStart)(JNIEnv *, jobject) {
    if (started.exchange(true)) return JNI_TRUE;
    if (pipe(input_pipe) != 0 || pipe(output_pipe) != 0) return JNI_FALSE;
    dup2(input_pipe[0], STDIN_FILENO);
    dup2(output_pipe[1], STDOUT_FILENO);
    setvbuf(stdout, nullptr, _IOLBF, 0);
    engine_in = fdopen(input_pipe[1], "w");
    engine_out = fdopen(output_pipe[0], "r");
    std::thread([]() { stockfish_main(); }).detach();
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL JNI_FN(nativeSend)(JNIEnv *env, jobject, jstring jcmd) {
    const char *cmd = env->GetStringUTFChars(jcmd, nullptr);
    if (engine_in) {
        fprintf(engine_in, "%s\n", cmd);
        fflush(engine_in);
    }
    env->ReleaseStringUTFChars(jcmd, cmd);
}

// Blocking read of one full output line (handles lines longer than the buffer,
// which the original bridge truncated — long "info ... pv" lines are common).
extern "C" JNIEXPORT jstring JNICALL JNI_FN(nativeReadLine)(JNIEnv *env, jobject) {
    if (!engine_out) return nullptr;
    std::string line;
    char buf[4096];
    while (fgets(buf, sizeof(buf), engine_out)) {
        line += buf;
        if (!line.empty() && line.back() == '\n') break;
    }
    if (line.empty()) return nullptr;
    while (!line.empty() && (line.back() == '\n' || line.back() == '\r')) line.pop_back();
    return env->NewStringUTF(line.c_str());
}
