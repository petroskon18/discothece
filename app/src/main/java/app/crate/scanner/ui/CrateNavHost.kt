package app.crate.scanner.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.crate.scanner.ui.home.HomeScreen
import app.crate.scanner.ui.release.ReleaseScreen
import app.crate.scanner.ui.settings.SettingsScreen
import app.crate.scanner.ui.shelf.ShelfPreviewScreen

@Composable
fun CrateNavHost() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = "home") {
        composable("home") {
            HomeScreen(onOpenSettings = { nav.navigate("settings") }, onOpenShelf = { nav.navigate("shelf") })
        }
        composable("settings") { SettingsScreen(onBack = { nav.popBackStack() }) }
        composable("shelf") {
            ShelfPreviewScreen(onBack = { nav.popBackStack() }, onOpen = { nav.navigate("release/$it") })
        }
        composable("release/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
            ReleaseScreen(onBack = { nav.popBackStack() })
        }
    }
}
