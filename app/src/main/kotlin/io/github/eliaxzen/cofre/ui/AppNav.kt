package io.github.eliaxzen.cofre.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.github.eliaxzen.cofre.AppGraph
import io.github.eliaxzen.cofre.security.BiometricUnlocker
import io.github.eliaxzen.cofre.ui.screens.LockScreen
import io.github.eliaxzen.cofre.ui.screens.SetupScreen
import io.github.eliaxzen.cofre.ui.theme.CofreColors
import io.github.eliaxzen.cofre.ui.theme.CofreMotion
import io.github.eliaxzen.cofre.vault.VaultState

object Routes {
    const val SETUP = "setup"
    const val LOCK = "lock"
    const val LIST = "list"
    const val ITEM = "item/{itemId}"
    const val EDIT = "edit/{itemId}" // itemId "new" creates
    const val SETTINGS = "settings"
}

private fun VaultState.route() =
    when (this) {
        VaultState.NoVault -> Routes.SETUP
        VaultState.Locked -> Routes.LOCK
        is VaultState.Unlocked -> Routes.LIST
    }

private val rootRoutes = setOf(Routes.SETUP, Routes.LOCK, Routes.LIST)

private fun AnimatedContentTransitionScope<NavBackStackEntry>.pushes() = targetState.destination.route !in rootRoutes

@Composable
fun AppNav(
    graph: AppGraph,
    unlocker: BiometricUnlocker,
) {
    val nav = rememberNavController()
    val target =
        graph.repo.state
            .collectAsState()
            .value
            .route()
    val start = remember { target } // later changes are applied by the effect below, not by rebuilding the graph
    NavHost(
        navController = nav,
        startDestination = start,
        enterTransition = {
            if (pushes()) {
                slideInHorizontally(
                    CofreMotion.springOffset,
                ) { it / 3 } + fadeIn(CofreMotion.spring)
            } else {
                fadeIn(CofreMotion.spring)
            }
        },
        exitTransition = { fadeOut(CofreMotion.spring) },
        popEnterTransition = { fadeIn(CofreMotion.spring) },
        popExitTransition = { slideOutHorizontally(CofreMotion.springOffset) { it / 3 } + fadeOut(CofreMotion.spring) },
    ) {
        composable(Routes.SETUP) { SetupScreen(graph) }
        composable(Routes.LOCK) { LockScreen(graph, unlocker) }
        // Placeholders below: Task 10 replaces them. Only item ids travel in routes.
        composable(Routes.LIST) { Placeholder("Cofre desbloqueado") }
        composable(Routes.ITEM) { Placeholder("Item") }
        composable(Routes.EDIT) { Placeholder("Editar") }
        composable(Routes.SETTINGS) { Placeholder("Ajustes") }
    }
    // The vault state drives the graph: lock/wipe/import clear the whole back stack, so no item screen survives a lock.
    val current by nav.currentBackStackEntryAsState()
    LaunchedEffect(target, current?.destination?.route) {
        val route = current?.destination?.route ?: return@LaunchedEffect
        val ok = if (target == Routes.LIST) route !in setOf(Routes.SETUP, Routes.LOCK) else route == target
        if (!ok) nav.navigate(target) { popUpTo(nav.graph.findStartDestination().id) { inclusive = true } }
    }
}

@Composable
private fun Placeholder(text: String) = Box(Modifier.fillMaxSize(), Alignment.Center) { Text(text, color = CofreColors.TextPrimary) }
