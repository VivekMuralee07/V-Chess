package com.vchess.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vchess.app.analysis.AnalysisViewModel
import com.vchess.app.data.Prefs
import com.vchess.app.game.GameViewModel
import com.vchess.app.puzzles.PuzzleViewModel
import com.vchess.app.ui.screens.AnalysisScreen
import com.vchess.app.ui.screens.EngineSetupScreen
import com.vchess.app.ui.screens.GameScreen
import com.vchess.app.ui.screens.HistoryScreen
import com.vchess.app.ui.screens.HomeScreen
import com.vchess.app.ui.screens.LocalSetupScreen
import com.vchess.app.ui.screens.OnlineScreen
import com.vchess.app.ui.screens.PuzzleScreen
import com.vchess.app.ui.screens.SettingsScreen
import com.vchess.app.ui.screens.StatsScreen
import com.vchess.app.ui.screens.TutorialScreen
import com.vchess.app.ui.theme.VChessTheme
import com.vchess.app.update.AppUpdater
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_VChess)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Prefs.settings.value.autoUpdateCheck) lifecycleScope.launch { AppUpdater.check(silent = true) }

        setContent { VChessTheme { AppRoot() } }
    }
}

/** The whole app: navigation graph and shared ViewModels. */
@androidx.compose.runtime.Composable
fun AppRoot() {
    val nav = rememberNavController()
    val gameVm: GameViewModel = viewModel()
    val analysisVm: AnalysisViewModel = viewModel()
    val puzzleVm: PuzzleViewModel = viewModel()
    fun go(route: String) = nav.navigate(route) { launchSingleTop = true }

    NavHost(nav, startDestination = "home",
        enterTransition = { slideInHorizontally(tween(260)) { it / 3 } + fadeIn(tween(260)) },
        exitTransition = { scaleOut(tween(260), targetScale = 0.94f) + fadeOut(tween(220)) },
        popEnterTransition = { scaleIn(tween(260), initialScale = 0.94f) + fadeIn(tween(260)) },
        popExitTransition = { slideOutHorizontally(tween(260)) { it / 3 } + fadeOut(tween(220)) },
    ) {
        composable("home") { HomeScreen(::go) { saved -> if (gameVm.resume(saved)) go("game") else com.vchess.app.data.ActiveGameStore.clear() } }
        composable("engineSetup") { EngineSetupScreen(gameVm, { nav.popBackStack() }) { nav.navigate("game") { popUpTo("home") } } }
        composable("localSetup") { LocalSetupScreen(gameVm, { nav.popBackStack() }) { nav.navigate("game") { popUpTo("home") } } }
        composable("online") {
            OnlineScreen({ nav.popBackStack() }) { nav.navigate("game") { popUpTo("home"); launchSingleTop = true } }
        }
        composable("game") {
            GameScreen(gameVm, onExit = { nav.popBackStack("home", false) }) { id -> nav.navigate("analysis/$id") }
        }
        composable("analysis/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            AnalysisScreen(analysisVm, entry.arguments?.getLong("id") ?: 0L) { nav.popBackStack() }
        }
        composable("history") { HistoryScreen({ nav.popBackStack() }) { id -> nav.navigate("analysis/$id") } }
        composable("puzzles") { PuzzleScreen(puzzleVm) { nav.popBackStack() } }
        composable("tutorial") { TutorialScreen { nav.popBackStack() } }
        composable("settings") { SettingsScreen { nav.popBackStack() } }
        composable("stats") { StatsScreen { nav.popBackStack() } }
    }
}
