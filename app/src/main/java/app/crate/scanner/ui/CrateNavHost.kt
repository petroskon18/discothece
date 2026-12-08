package app.crate.scanner.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.crate.scanner.ui.library.LibraryScreen
import app.crate.scanner.ui.release.ReleaseScreen
import app.crate.scanner.ui.settings.SettingsScreen

@Composable
fun CrateNavHost() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = "library") {
        composable("library") {
            LibraryScreen(onOpen = { nav.navigate("release/$it") }, onOpenSettings = { nav.navigate("settings") })
        }
        composable("settings") { SettingsScreen(onBack = { nav.popBackStack() }) }
        composable("release/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
            ReleaseScreen(onBack = { nav.popBackStack() })
        }
    }
}
