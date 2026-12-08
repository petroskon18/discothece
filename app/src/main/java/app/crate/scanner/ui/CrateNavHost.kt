package app.crate.scanner.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.crate.scanner.ui.library.LibraryScreen
import app.crate.scanner.ui.release.ReleaseScreen
import app.crate.scanner.ui.scan.CrateScreen
import app.crate.scanner.ui.scan.ScannerScreen
import app.crate.scanner.ui.settings.SettingsScreen

@Composable
fun CrateNavHost() {
    val nav = rememberNavController()
    NavHost(nav, startDestination = "library") {
        composable("library") {
            LibraryScreen(
                onOpen = { nav.navigate("release/$it") },
                onOpenSettings = { nav.navigate("settings") },
                onScan = { nav.navigate("scan") },
                onOpenCrate = { nav.navigate("crate") },
            )
        }
        composable("scan") {
            ScannerScreen(
                onDone = { nav.popBackStack() },
                // Scanner -> crate replaces the scanner, so Back from the crate returns to the library.
                onReview = { nav.navigate("crate") { popUpTo("scan") { inclusive = true } } },
            )
        }
        composable("crate") {
            CrateScreen(
                onBack = { nav.popBackStack() },
                onScan = { nav.navigate("scan") { popUpTo("crate") { inclusive = true } } },
            )
        }
        composable("settings") { SettingsScreen(onBack = { nav.popBackStack() }) }
        composable("release/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
            ReleaseScreen(onBack = { nav.popBackStack() })
        }
    }
}
