package app.crate.scanner.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.navigation.NavBackStackEntry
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
    NavHost(
        nav,
        startDestination = "library",
        enterTransition = Push.enter,
        exitTransition = Push.exit,
        popEnterTransition = Push.popEnter,
        popExitTransition = Push.popExit,
    ) {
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

/**
 * Screens slide like sheets on a pile instead of the default 700 ms crossfade. The new screen
 * comes in from the right over the old one, which shifts a little to the left; Back reverses it.
 * The swipe-back gesture (predictive back) scrubs the pop transition, so the top screen follows
 * the finger and the library is visible underneath. Opaque screens only, no fading.
 */
private object Push {
    private val decelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f) // Material "emphasized decelerate"
    private const val MS = 320
    private fun <T> spec() = tween<T>(MS, easing = decelerate)

    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition =
        { slideInHorizontally(spec()) { it } }
    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition =
        { slideOutHorizontally(spec()) { -it / 4 } }
    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition =
        { slideInHorizontally(spec()) { -it / 4 } }
    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition =
        { slideOutHorizontally(spec()) { it } }
}
