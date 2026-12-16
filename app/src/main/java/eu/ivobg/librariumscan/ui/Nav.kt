package eu.ivobg.librariumscan.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import eu.ivobg.librariumscan.MainViewModel

@Composable
fun AppNav(vm: MainViewModel) {
    val nav = rememberNavController()
    val settings by vm.settings.collectAsState()
    NavHost(
        navController = nav,
        startDestination = if (settings.ready) "scan" else "settings",
        enterTransition = { fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 12 } },
        exitTransition = { fadeOut(tween(160)) },
        popEnterTransition = { fadeIn(tween(220)) },
        popExitTransition = { fadeOut(tween(160)) + slideOutVertically(tween(220)) { it / 12 } },
    ) {
        composable("scan") {
            ScanScreen(
                vm = vm,
                onIsbn = { raw ->
                    if (vm.wishMode.value) {
                        vm.wish(raw)
                    } else {
                        val ok = vm.open(raw)
                        if (ok) nav.navigate("details")
                        ok
                    }
                },
                onSettings = { nav.navigate("settings") },
                onWishlist = { nav.navigate("wishlist") },
                onQueue = { nav.navigate("queue") },
            )
        }
        composable("queue") {
            QueueScreen(vm, onBack = { nav.popBackStack() })
        }
        composable("wishlist") {
            WishlistScreen(vm, onBack = { nav.popBackStack() })
        }
        composable("details") {
            DetailsScreen(vm, onBack = { nav.popBackStack() })
        }
        composable("settings") {
            SettingsScreen(vm, onDone = {
                if (!nav.popBackStack()) nav.navigate("scan") { popUpTo("settings") { inclusive = true } }
            })
        }
    }
}
