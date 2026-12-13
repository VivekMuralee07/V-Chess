package com.vchess.app

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.School
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vchess.app.analysis.AnalysisViewModel
import com.vchess.app.data.ActiveGameStore
import com.vchess.app.data.Prefs
import com.vchess.app.game.GameViewModel
import com.vchess.app.puzzles.PuzzleViewModel
import com.vchess.app.ui.screens.AnalysisScreen
import com.vchess.app.ui.screens.GameScreen
import com.vchess.app.ui.screens.HistoryScreen
import com.vchess.app.ui.screens.LearnScreen
import com.vchess.app.ui.screens.OnlineScreen
import com.vchess.app.ui.screens.OpeningStudyScreen
import com.vchess.app.ui.screens.OpeningsScreen
import com.vchess.app.ui.screens.BoardEditorScreen
import com.vchess.app.openings.OpeningStudyViewModel
import com.vchess.app.ui.screens.PlayScreen
import com.vchess.app.ui.screens.ProfileScreen
import com.vchess.app.ui.screens.PuzzleScreen
import com.vchess.app.ui.screens.SettingsScreen
import com.vchess.app.ui.screens.StatsScreen
import com.vchess.app.ui.screens.TutorialScreen
import com.vchess.app.ui.components.screenBackground
import com.vchess.app.ui.theme.VChessTheme
import com.vchess.app.ui.theme.VColors
import com.vchess.app.update.AppUpdater
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_VChess)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        DeepLinks.from(intent)
        if (Prefs.settings.value.autoUpdateCheck) lifecycleScope.launch { AppUpdater.check(silent = true) }
        setContent {
            val settings by Prefs.settings.collectAsState()
            val base = androidx.compose.ui.platform.LocalDensity.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(base.density, base.fontScale * settings.textScale)) {
                VChessTheme(settings.themeMode) { AppRoot() }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        DeepLinks.from(intent)
    }
}

/** Where a notification or the home-screen widget asked to go. */
object DeepLinks {
    var pending by androidx.compose.runtime.mutableStateOf<String?>(null)
    fun from(intent: android.content.Intent?) {
        intent?.getStringExtra(com.vchess.app.daily.DailyWidget.EXTRA_OPEN)?.let { pending = it }
        intent?.removeExtra(com.vchess.app.daily.DailyWidget.EXTRA_OPEN)
    }
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)
private val tabs = listOf(
    Tab("play", "Play", Icons.Filled.PlayCircle),
    Tab("puzzles", "Puzzles", Icons.Filled.Extension),
    Tab("openings", "Openings", Icons.AutoMirrored.Filled.MenuBook),
    Tab("stats", "Stats", Icons.Filled.BarChart),
    Tab("learn", "Learn", Icons.Filled.School),
    Tab("profile", "Profile", Icons.Filled.Person),
)

/** The whole app: bottom-navigation tabs, full-screen pages above them, and the shared ViewModels. */
@Composable
fun AppRoot() {
    val nav = rememberNavController()
    val gameVm: GameViewModel = viewModel()
    val analysisVm: AnalysisViewModel = viewModel()
    val puzzleVm: PuzzleViewModel = viewModel()
    val settings by Prefs.settings.collectAsState()

    // Status/navigation bar icons follow the app theme (not just the system setting).
    val palette = com.vchess.app.ui.theme.paletteFor(settings.themeMode, isSystemInDarkTheme())
    val dark = palette.dark
    val activity = LocalActivity.current as? ComponentActivity
    LaunchedEffect(palette) {
        VColors.palette = palette
        val style = if (dark) SystemBarStyle.dark(AndroidColor.TRANSPARENT) else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        activity?.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    fun go(route: String) = nav.navigate(route) { launchSingleTop = true }
    fun selectTab(route: String) = nav.navigate(route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true; restoreState = true
    }
    fun startGame() = nav.navigate("game") { launchSingleTop = true }
    fun openStudy(key: String, practice: Boolean = false) = go("opening/${android.net.Uri.encode(key)}?practice=$practice")
    fun playFrom(fen: String, color: String, title: String) { com.vchess.app.data.PendingSetup.request(fen, color, title); selectTab("play") }

    val link = DeepLinks.pending
    LaunchedEffect(link) {
        if (link == com.vchess.app.daily.DailyWidget.OPEN_POTD) {
            selectTab("puzzles"); puzzleVm.loadPuzzleOfTheDay()
        }
        DeepLinks.pending = null
    }

    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showTabs = tabs.any { it.route == route }

    Column(Modifier.fillMaxSize().screenBackground()) {
        Box(Modifier.weight(1f)) {
            NavHost(nav, startDestination = "play",
                enterTransition = { if (initialState.destination.route in tabs.map { it.route } && targetState.destination.route in tabs.map { it.route }) fadeIn(tween(160)) else slideInHorizontally(tween(240)) { it / 4 } + fadeIn(tween(240)) },
                exitTransition = { fadeOut(tween(160)) },
                popEnterTransition = { fadeIn(tween(200)) },
                popExitTransition = { slideOutHorizontally(tween(220)) { it / 4 } + fadeOut(tween(200)) },
            ) {
                composable("play") {
                    PlayScreen(gameVm, go = ::go, selectTab = ::selectTab, onStarted = ::startGame,
                        onResume = { saved -> if (gameVm.resume(saved)) startGame() else ActiveGameStore.clear() })
                }
                composable("puzzles") { PuzzleScreen(puzzleVm, onBack = null) }
                composable("openings") { OpeningsScreen(open = { key -> openStudy(key) }, review = { key -> openStudy(key, practice = true) }) }
                composable("stats") { StatsScreen(onBack = null) }
                composable("learn") { LearnScreen(go = ::go, selectTab = ::selectTab, startDrill = { d -> gameVm.startEndgameDrill(d); startGame() }) }
                composable("profile") { ProfileScreen(go = ::go, selectTab = ::selectTab) }

                composable("online") { OnlineScreen({ nav.popBackStack() }, { startGame() }, onWatch = { go("spectate") }) }
                composable("spectate") { com.vchess.app.ui.screens.SpectateScreen { nav.popBackStack() } }
                composable("game") {
                    GameScreen(gameVm, onExit = { if (!nav.popBackStack("play", false)) selectTab("play") }) { id -> nav.navigate("analysis/$id") }
                }
                composable("analysis/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                    AnalysisScreen(analysisVm, entry.arguments?.getLong("id") ?: 0L) { nav.popBackStack() }
                }
                composable("history") { HistoryScreen({ nav.popBackStack() }) { id -> nav.navigate("analysis/$id") } }
                composable("tutorial/{page}", arguments = listOf(navArgument("page") { type = NavType.IntType })) { entry ->
                    TutorialScreen(startPage = entry.arguments?.getInt("page") ?: 0) { nav.popBackStack() }
                }
                composable("opening/{key}?practice={practice}", arguments = listOf(navArgument("key") { type = NavType.StringType },
                    navArgument("practice") { type = NavType.BoolType; defaultValue = false })) { entry ->
                    val studyVm: OpeningStudyViewModel = viewModel()
                    OpeningStudyScreen(studyVm, entry.arguments?.getString("key") ?: "", onBack = { nav.popBackStack() },
                        open = { key -> openStudy(key) }, practice = entry.arguments?.getBoolean("practice") == true,
                        playFrom = { fen, color -> playFrom(fen, color, "From the study board") })
                }
                composable("editor") {
                    BoardEditorScreen(onBack = { nav.popBackStack() }, analyse = { fen -> openStudy("f:$fen") },
                        play = { fen, color -> playFrom(fen, color, "From the board editor") })
                }
                composable("import") { com.vchess.app.ui.screens.ImportScreen({ nav.popBackStack() }) { id -> nav.navigate("analysis/$id") } }
                composable("settings") { SettingsScreen { nav.popBackStack() } }
            }
        }
        if (showTabs) {
            HorizontalDivider(color = VColors.Outline)
            NavigationBar(containerColor = if (VColors.colorful) Color(0xCC1A0E3A) else VColors.Surface, tonalElevation = androidx.compose.ui.unit.Dp(0f)) {
                tabs.forEach { t ->
                    NavigationBarItem(
                        selected = route == t.route, onClick = { selectTab(t.route) },
                        icon = { Icon(t.icon, t.label) }, label = { Text(t.label, maxLines = 1, softWrap = false, fontSize = androidx.compose.ui.unit.TextUnit(11f, androidx.compose.ui.unit.TextUnitType.Sp)) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = VColors.tint(tabs.indexOf(t)), selectedTextColor = VColors.tint(tabs.indexOf(t)),
                            indicatorColor = VColors.AccentSoft, unselectedIconColor = VColors.TextDim, unselectedTextColor = VColors.TextDim),
                    )
                }
            }
        }
    }
}
