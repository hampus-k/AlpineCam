package com.alpinecam.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.alpinecam.AppContainer
import com.alpinecam.ui.analysis.AnalysisScreen
import com.alpinecam.ui.analysis.AnalysisViewModel
import com.alpinecam.ui.camera.CameraScreen
import com.alpinecam.ui.camera.CameraViewModel
import com.alpinecam.ui.home.HomeScreen
import com.alpinecam.ui.home.HomeViewModel
import com.alpinecam.ui.racers.RacersScreen
import com.alpinecam.ui.racers.RacersViewModel
import com.alpinecam.ui.session.SessionDetailScreen
import com.alpinecam.ui.session.SessionDetailViewModel
import com.alpinecam.ui.session.SessionEditScreen
import com.alpinecam.ui.session.SessionEditViewModel
import com.alpinecam.ui.settings.SettingsScreen
import com.alpinecam.ui.settings.SettingsViewModel

private object Routes {
    const val HOME = "home"
    const val RACERS = "racers"
    const val SETTINGS = "settings"
    const val SESSION_NEW = "session/new"
    const val SESSION_EDIT = "session/{id}/edit"
    const val SESSION = "session/{id}"
    const val CAMERA = "camera/{id}"
    const val ANALYSIS = "clip/{id}/analysis"

    fun sessionEdit(id: Long) = "session/$id/edit"
    fun session(id: Long) = "session/$id"
    fun camera(id: Long) = "camera/$id"
    fun analysis(clipId: Long) = "clip/$clipId/analysis"
}

private val idArg = listOf(navArgument("id") { type = NavType.LongType })

@Composable
fun AlpineCamNavHost(container: AppContainer) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = Routes.HOME) {
        composable(Routes.HOME) {
            val vm = viewModel { HomeViewModel(container) }
            HomeScreen(
                vm = vm,
                onOpenSession = { nav.navigate(Routes.session(it)) },
                onNewSession = { nav.navigate(Routes.SESSION_NEW) },
                onQuickStarted = { id ->
                    nav.navigate(Routes.session(id))
                    nav.navigate(Routes.camera(id))
                },
                onRacers = { nav.navigate(Routes.RACERS) },
                onSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.RACERS) {
            val vm = viewModel { RacersViewModel(container) }
            RacersScreen(vm = vm, onBack = { nav.popBackStack() })
        }
        composable(Routes.SETTINGS) {
            val vm = viewModel { SettingsViewModel(container) }
            SettingsScreen(vm = vm, onBack = { nav.popBackStack() })
        }
        composable(Routes.SESSION_NEW) {
            val vm = viewModel { SessionEditViewModel(container, null) }
            SessionEditScreen(
                vm = vm,
                onBack = { nav.popBackStack() },
                onSaved = { id ->
                    nav.navigate(Routes.session(id)) { popUpTo(Routes.HOME) }
                },
            )
        }
        composable(Routes.SESSION_EDIT, arguments = idArg) { entry ->
            val id = entry.arguments!!.getLong("id")
            val vm = viewModel { SessionEditViewModel(container, id) }
            SessionEditScreen(vm = vm, onBack = { nav.popBackStack() }, onSaved = { nav.popBackStack() })
        }
        composable(Routes.SESSION, arguments = idArg) { entry ->
            val id = entry.arguments!!.getLong("id")
            val vm = viewModel { SessionDetailViewModel(container, id) }
            SessionDetailScreen(
                vm = vm,
                onBack = { nav.popBackStack() },
                onEdit = { nav.navigate(Routes.sessionEdit(id)) },
                onCamera = { nav.navigate(Routes.camera(id)) },
                onAnalyze = { nav.navigate(Routes.analysis(it)) },
                onDeleted = { nav.popBackStack(Routes.HOME, inclusive = false) },
            )
        }
        composable(Routes.CAMERA, arguments = idArg) { entry ->
            val id = entry.arguments!!.getLong("id")
            val vm = viewModel { CameraViewModel(container, id) }
            CameraScreen(vm = vm, volumeKeys = container.volumeKeys, onBack = { nav.popBackStack() })
        }
        composable(Routes.ANALYSIS, arguments = idArg) { entry ->
            val id = entry.arguments!!.getLong("id")
            val vm = viewModel { AnalysisViewModel(container, id) }
            AnalysisScreen(vm = vm, onBack = { nav.popBackStack() })
        }
    }
}
