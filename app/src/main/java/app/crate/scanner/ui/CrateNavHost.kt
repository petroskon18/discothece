package app.crate.scanner.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateDp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.crate.scanner.ui.library.LibraryScreen
import app.crate.scanner.ui.photo.PhotoScreen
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
        predictivePopEnterTransition = Push.predictiveEnter,
        predictivePopExitTransition = Push.predictiveExit,
    ) {
        composable("library") {
            ScreenCard {
                LibraryScreen(
                    onOpen = { nav.navigate("release/$it") },
                    onOpenSettings = { nav.navigate("settings") },
                    onScan = { nav.navigate("scan") },
                    onOpenCrate = { nav.navigate("crate") },
                )
            }
        }
        composable("scan") {
            ScreenCard {
                ScannerScreen(
                    onDone = { nav.popBackStack() },
                    onPhoto = { nav.navigate("photo") },
                    // Scanner -> crate replaces the scanner, so Back from the crate returns to the library.
                    onReview = { nav.navigate("crate") { popUpTo("scan") { inclusive = true } } },
                )
            }
        }
        composable("crate") {
            ScreenCard {
                CrateScreen(
                    onBack = { nav.popBackStack() },
                    onScan = { nav.navigate("scan") { popUpTo("crate") { inclusive = true } } },
                )
            }
        }
        composable("photo") { ScreenCard { PhotoScreen(onBack = { nav.popBackStack() }) } }
        composable("settings") { ScreenCard { SettingsScreen(onBack = { nav.popBackStack() }) } }
        composable("release/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) {
            ScreenCard { ReleaseScreen(onBack = { nav.popBackStack() }) }
        }
    }
}

/**
 * Instead of the default 700 ms crossfade: a new screen slides in from the right over the old
 * one, which shifts a little to the left. Going back lifts the top screen off as a card.
 */
/**
 * Screens are cards: square and flat at rest, with corners and a shadow that grow as a screen
 * leaves or arrives. The swipe-back gesture scrubs this along with the shrink, so the screen
 * being dismissed reads as a card lifted off the one underneath.
 */
@Composable
private fun AnimatedVisibilityScope.ScreenCard(content: @Composable () -> Unit) {
    val moving = { s: EnterExitState -> s != EnterExitState.Visible }
    val corner by transition.animateDp(label = "card corner") { if (moving(it)) 28.dp else 0.dp }
    val lift by transition.animateDp(label = "card shadow") { if (moving(it)) 12.dp else 0.dp }
    val shape = RoundedCornerShape(corner)
    Box(
        Modifier.fillMaxSize()
            .shadow(lift, shape, clip = false)
            .clip(shape)
            .background(MaterialTheme.colorScheme.background),
    ) { content() }
}

private object Push {
    private val decelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f) // Material "emphasized decelerate"
    private const val MS = 320
    private fun <T> spec() = tween<T>(MS, easing = decelerate)

    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition =
        { slideInHorizontally(spec()) { it } }
    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition =
        { slideOutHorizontally(spec()) { -it / 4 } }
    // Back (Material 3 Expressive style): the leaving screen shrinks like a card and fades away;
    // the screen underneath grows into place. The swipe-back gesture scrubs this; on release
    // NavHost switches to the regular pop spec, so both must be the same or the card would snap.
    private const val BACK_MS = 500

    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        // Linear, because the gesture scrubs it: ~0.9 at the end of a typical swipe (like the
        // platform's back preview), then it keeps shrinking after you let go...
        scaleOut(tween(BACK_MS, easing = LinearEasing), targetScale = 0.75f) +
            // ...and only fades in the last quarter, so the card's edge stays visible as it falls away.
            fadeOut(keyframes { durationMillis = BACK_MS; 1f at BACK_MS * 3 / 4; 0f at BACK_MS })
    }
    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        scaleIn(tween(BACK_MS, easing = LinearEasing), initialScale = 0.94f)
    }
    val predictiveExit: AnimatedContentTransitionScope<NavBackStackEntry>.(Int) -> ExitTransition = { popExit() }
    val predictiveEnter: AnimatedContentTransitionScope<NavBackStackEntry>.(Int) -> EnterTransition = { popEnter() }
}
