# V-Chess ♞

A graphics-rich chess app for Android, written in Kotlin with Jetpack Compose.

- **Rules engine:** [alluhemanth/chess-core-kmp](https://github.com/alluhemanth/chess-core-kmp) (`io.github.alluhemanth:chess-core:1.0.2`). It handles move generation, FEN/SAN/PGN, castling, en passant, promotion and draws.
- **Computer opponent:** Stockfish 17.1 NNUE, compiled with the NDK through a JNI bridge adapted from [BenjyRead/JNI-Stockfish](https://github.com/BenjyRead/JNI-Stockfish).

<p align="center">
<img src="docs/screenshots/01_home.jpg" width="200"> <img src="docs/screenshots/03_game.jpg" width="200">
<img src="docs/screenshots/05_puzzles.jpg" width="200"> <img src="docs/screenshots/04_tutorial.jpg" width="200">
</p>

## Features

| | |
|---|---|
| **Play vs Computer** | 10 levels from 🐣 Novice (~400) to 🐟 Stockfish Max (3500). The weakest levels play like humans by picking from Stockfish's top moves. Hints and takebacks are available, and you can start from a custom FEN. |
| **Online multiplayer** | Create a **public** room (listed in the lobby) or a **private** one, and share its 6-letter code. Players join by code or from the public list. Includes clock sync, draw offers, resign, rematch, chat and quick emotes. No account or server setup is needed. |
| **Quick pair & spectating** | **Quick pair** matches you with anyone seeking the same time control. Public games in progress are listed under **Watch live games**, and anyone can follow the moves and clocks. |
| **Pass & Play** | Two players on one device. |
| **Time controls** | 🚀 Bullet (½+0, 1+0, 1+1, 2+1) · ⚡ Blitz (3+0, 3+2, 5+0, 5+3) · ⏱ Rapid (10+0, 10+5, 15+10, 20+0) · 🏛 Classical (30+0, 30+20, 45+15, 60+30) · ∞ Casual. Uses Fischer increments, a low-time warning, and the timeout-vs-insufficient-material rule. |
| **AI game review** | After every game, Stockfish evaluates each position and labels each move Brilliant / Great / Best / Excellent / Good / Book / Inaccuracy / Mistake / Missed win / Blunder. You get per-side accuracy, an estimated performance rating, an interactive eval graph and best-move arrows. The **AI Coach** writes a plain-English review using Claude (add your API key in Settings) and falls back to an offline coach without a key. |
| **Puzzles** | 844 bundled Lichess puzzles (CC0), rated 400–2800, filterable by theme. Puzzle rating, streaks, the **daily Lichess puzzle**, fresh puzzles from Lichess, and **import** from a Lichess CSV, JSON, or `FEN;uci uci …` lines. |
| **Puzzle Rush & daily streak** | Solve as many puzzles as you can in 3 minutes (3 lives; puzzles get harder as you go). A day streak counts days with a solved puzzle, finished game or drill. Optional daily reminder notification and a **home-screen widget** with the puzzle of the day. |
| **Training** | **Endgame trainer** with 9 drills (basic mates, opposition, Lucena, Philidor, bishop + knight) played against Stockfish. **My repertoire** schedules opening lines for spaced-repetition review. Start a bot game from any opening position, or set up a position in the **board editor** and analyse or play it. |
| **Import games** | Fetch your recent games from **Lichess** or **Chess.com** by username and review them with Stockfish and the AI coach. |
| **Share** | Share a position as a picture or a whole game as an animated GIF. |
| **Accessibility** | TalkBack reads every square ("e4, white knight") and double-tap moves pieces. Also a high-contrast board and larger text sizes. |
| **Backup & restore** | Export games, ratings, progress and settings to a JSON file and restore them on another phone. The Claude API key is never included. |
| **Tutorial ("i" button)** | 14 illustrated lessons with live board diagrams and animated demos: the board, every piece, castling, en passant, promotion, check/checkmate, draws, time controls and strategy tips. |
| **Graphics** | Procedurally rendered wooden boards (walnut, maple, ebony, teak) plus marble, club and neon styles, with grain, knots, bevels, lacquer sheen and a raised frame. Pieces have lacquered gradient shading with specular highlights and contact shadows. Animations include piece slides with lift, drag-and-drop with pick-up scaling, capture particle bursts, a pulsing check glow, a 3D card-flip board rotation, confetti, an aurora background, a shimmering title and an auto-playing 3D hero board (Morphy's Opera Game). |
| **In-app updates** | Checks GitHub Releases, downloads the new APK with progress, and installs it through the system package installer. |
| **Extras** | Game history, PGN import and share, synthesized wooden sound effects, haptics and themes. |

## Building

Requirements: JDK 17+, Android SDK 36, NDK `27.2.12479018`, and CMake `3.22.1`.

```bash
./gradlew :app:assembleDebug          # full build with Stockfish
./gradlew :app:assembleDebug -PskipNative=true   # fast build, uses the built-in lite engine
./gradlew :app:testDebugUnitTest -PskipNative=true
SHOTS=1 ./gradlew :app:testDebugUnitTest -PskipNative=true --tests '*ScreenshotTest*'   # renders screens to app/build/shots
```

The two Stockfish NNUE networks (`nn-1c0000000000.nnue`, about 75 MB, and `nn-37f18f62d772.nnue`) are not bundled in the APK: the app downloads them on first launch (`engine/EngineNets.kt`, checked by SHA-256) and uses the built-in V-Chess Lite engine until they arrive. Native libraries are built for `arm64-v8a`, `armeabi-v7a` and `x86_64`. On any other ABI, the app falls back to a pure-Kotlin engine.

## Releases & in-app updates

`.github/workflows/android.yml` runs the tests and builds a release APK on every push. When you push a tag such as `v1.1.0`, it also publishes a GitHub Release with the APK attached. The in-app updater reads `releases/latest` from the repository set in `BuildConfig.UPDATE_REPO` (`VivekMuralee07/V-Chess`).

Android only installs an update over an existing install when both APKs share the same signing key. Add these repository secrets so every release is signed with your key:

| Secret | Value |
|---|---|
| `VCHESS_KEYSTORE_B64` | `base64 -w0 release.jks` |
| `VCHESS_KEYSTORE_PASSWORD` | keystore password |
| `VCHESS_KEY_ALIAS` | key alias |
| `VCHESS_KEY_PASSWORD` | key password |

Create a key with `keytool -genkey -v -keystore release.jks -keyalg RSA -keysize 2048 -validity 10000 -alias vchess`. Without these secrets, CI signs with a temporary debug key and updates between builds won't install over each other.

## Multiplayer architecture

Rooms are relayed through MQTT over secure WebSockets, using a minimal MQTT 3.1.1 client in `online/MqttWsClient.kt`. Public brokers (EMQX, HiveMQ, Mosquitto) are tried in turn, and you can set your own broker in Settings.

- Public rooms are retained messages on `vchess/v1/lobby/<CODE>`.
- Game traffic goes to `vchess/v1/room/<CODE>`.
- The host decides colours. Each move carries both clocks, and heartbeats detect when a player leaves.

Public brokers are shared infrastructure, so for production use run your own (for example Mosquitto or EMQX with TLS and auth).

## Project layout

```
app/src/main/
├── cpp/                  bridge.cpp + CMakeLists.txt (JNI) and vendored Stockfish 17.1 sources
├── assets/               puzzles.json, openings, piece sets
└── java/com/vchess/app/
    ├── chess/            ChessModel (wraps chess-core-kmp), TimeControl
    ├── engine/           StockfishBridge (JNI), StockfishEngine (UCI), FallbackEngine, Difficulty
    ├── analysis/         GameAnalyzer (move classification, accuracy), AiCoach (Claude)
    ├── online/           MQTT client, room protocol, OnlineSession
    ├── puzzles/          repository (bundled/Lichess/import) and trainer ViewModel
    ├── game/             GameViewModel (clocks, engine turns, online sync)
    ├── update/           AppUpdater (GitHub Releases)
    └── ui/               board renderer, components, screens, theme
```

## Licenses & credits

V-Chess bundles Stockfish and code from JNI-Stockfish, both **GPL-3.0**, so distributed builds of the app must comply with GPL-3.0.

- chess-core-kmp: MIT
- Piece artwork: Cburnett set (CC BY-SA 3.0), via lichess
- Puzzles: Lichess open database (CC0)
