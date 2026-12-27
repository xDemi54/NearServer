package com.nearserver.app.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nearserver.app.ui.dashboard.DashboardScreen
import com.nearserver.app.ui.files.FilesScreen
import com.nearserver.app.ui.files.UploadSettingsScreen

/** Sub-screen of Pliki: "Przyjmuj pliki" ⋮ settings. Not a bottom-bar tab. */
private const val UPLOAD_SETTINGS_ROUTE = "files/upload-settings"

/** Root UI: a Scaffold with the bottom navigation bar hosting the two sections. */
@Composable
fun MainScaffold() {
    val navController = rememberNavController()
    Scaffold(
        bottomBar = { BottomBar(navController) },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Destination.DASHBOARD.route,
            modifier = Modifier.padding(padding),
        ) {
            composable(Destination.DASHBOARD.route) {
                DashboardScreen(
                    onOpenFiles = {
                        navController.navigate(Destination.FILES.route) {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )
            }
            composable(Destination.FILES.route) {
                FilesScreen(onOpenUploadSettings = {
                    navController.navigate(UPLOAD_SETTINGS_ROUTE) { launchSingleTop = true }
                })
            }
            composable(UPLOAD_SETTINGS_ROUTE) {
                UploadSettingsScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}

@Composable
private fun BottomBar(navController: NavHostController) {
    NavigationBar {
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentDestination = backStackEntry?.destination
        Destination.entries.forEach { dest ->
            val selected = currentDestination?.hierarchy?.any {
                it.route == dest.route || (dest == Destination.FILES && it.route == UPLOAD_SETTINGS_ROUTE)
            } == true
            NavigationBarItem(
                selected = selected,
                onClick = {
                    navController.navigate(dest.route) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = { Icon(dest.icon, contentDescription = null) },
                label = { Text(stringResource(dest.labelRes)) },
            )
        }
    }
}
