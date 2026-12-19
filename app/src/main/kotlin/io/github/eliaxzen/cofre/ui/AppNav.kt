package io.github.eliaxzen.cofre.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.github.eliaxzen.cofre.AppGraph
import io.github.eliaxzen.cofre.security.BiometricUnlocker
import io.github.eliaxzen.cofre.ui.screens.AutofillSettingsScreen
import io.github.eliaxzen.cofre.ui.screens.DetailScreen
import io.github.eliaxzen.cofre.ui.screens.EditScreen
import io.github.eliaxzen.cofre.ui.screens.ListScreen
import io.github.eliaxzen.cofre.ui.screens.LockScreen
import io.github.eliaxzen.cofre.ui.screens.NEW_ITEM_ID
import io.github.eliaxzen.cofre.ui.screens.SettingsScreen
import io.github.eliaxzen.cofre.ui.screens.SetupScreen
import io.github.eliaxzen.cofre.ui.theme.CofreMotion
import io.github.eliaxzen.cofre.vault.VaultState

object Routes {
    const val SETUP = "setup"
    const val LOCK = "lock"
    const val LIST = "list"
    const val ITEM = "item/{itemId}"
    const val EDIT = "edit/{itemId}" // itemId "new" creates
    const val SETTINGS = "settings"
    const val AUTOFILL_SETTINGS = "autofill-settings"
}

private fun VaultState.route() =
    when (this) {
        VaultState.NoVault -> Routes.SETUP
        VaultState.Locked -> Routes.LOCK
        is VaultState.Unlocked -> Routes.LIST
    }

private val rootRoutes = setOf(Routes.SETUP, Routes.LOCK, Routes.LIST)

/** Pop only a settled screen that has something below it. */
internal fun canPop(
    resumed: Boolean,
    hasPrevious: Boolean,
) = resumed && hasPrevious

private fun AnimatedContentTransitionScope<NavBackStackEntry>.pushes() = targetState.destination.route !in rootRoutes

@OptIn(ExperimentalSharedTransitionApi::class)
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

    // Ignore a second tap while the first push is still animating.
    fun go(route: String) {
        if (nav.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) nav.navigate(route)
    }
    // SharedTransitionLayout wraps the whole NavHost so list and detail can share the icon and bounds.

    // Every Voltar/Cancelar goes through here: a double tap must not pop the root entry.
    fun back() {
        val entry = nav.currentBackStackEntry
        if (canPop(entry?.lifecycle?.currentState == Lifecycle.State.RESUMED, nav.previousBackStackEntry != null)) {
            nav.popBackStack()
        }
    }
    SharedTransitionLayout {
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
            // Only item ids travel in routes, never secrets.
            composable(Routes.LIST) {
                ListScreen(
                    graph,
                    onOpen = { go("item/$it") },
                    onNew = { go("edit/$NEW_ITEM_ID") },
                    onSettings = { go(Routes.SETTINGS) },
                    shared = this@SharedTransitionLayout,
                    visibility = this@composable,
                )
            }
            composable(Routes.ITEM) { entry ->
                DetailScreen(
                    graph,
                    itemId = entry.arguments?.getString("itemId").orEmpty(),
                    onBack = ::back,
                    onEdit = { go("edit/$it") },
                    shared = this@SharedTransitionLayout,
                    visibility = this@composable,
                )
            }
            composable(Routes.EDIT) { entry ->
                EditScreen(graph, entry.arguments?.getString("itemId").orEmpty(), onDone = ::back)
            }
            composable(Routes.SETTINGS) { SettingsScreen(graph, unlocker, onBack = ::back, onAutofill = { go(Routes.AUTOFILL_SETTINGS) }) }
            composable(Routes.AUTOFILL_SETTINGS) { AutofillSettingsScreen(graph, onBack = ::back) }
        }
    }
    // The vault state drives the graph: lock/wipe/import clear the whole back stack, so no item screen survives a lock.
    val current by nav.currentBackStackEntryAsState()
    LaunchedEffect(target, current?.destination?.route) {
        val route = current?.destination?.route ?: return@LaunchedEffect
        val ok = if (target == Routes.LIST) route !in setOf(Routes.SETUP, Routes.LOCK) else route == target
        // The graph id pops every entry, even when the start destination already left the stack.
        if (!ok) nav.navigate(target) { popUpTo(nav.graph.id) { inclusive = true } }
    }
}
