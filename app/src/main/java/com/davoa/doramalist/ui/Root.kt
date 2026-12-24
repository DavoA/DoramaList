package com.davoa.doramalist.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.davoa.doramalist.ui.detail.DetailScreen
import com.davoa.doramalist.ui.home.HomeScreen
import com.davoa.doramalist.ui.library.LibraryScreen
import com.davoa.doramalist.ui.person.PersonScreen
import com.davoa.doramalist.ui.search.SearchScreen
import com.davoa.doramalist.ui.settings.SettingsScreen
import com.davoa.doramalist.ui.telegram.TelegramScreen

private enum class TabItem(val route: String, val title: String, val icon: ImageVector) {
    HOME("home", "Главная", Icons.Rounded.Home),
    SEARCH("search", "Поиск", Icons.Rounded.Search),
    TELEGRAM("telegram", "Telegram", Icons.AutoMirrored.Rounded.Send),
    LIBRARY("library", "Мои", Icons.Rounded.Favorite),
    SETTINGS("settings", "Настройки", Icons.Rounded.Settings),
}

@Composable
fun Root(openShow: Int?, onShowOpened: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val system = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottom = PaddingValues(bottom = 80.dp + system)

    fun open(id: Int) = nav.navigate("show/$id") { launchSingleTop = true }

    LaunchedEffect(openShow) {
        if (openShow != null) {
            open(openShow)
            onShowOpened()
        }
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box {
            NavHost(
                nav,
                startDestination = TabItem.HOME.route,
                modifier = Modifier.fillMaxSize(),
                enterTransition = { fadeIn(tween(280)) + scaleIn(tween(280), initialScale = 0.96f) },
                exitTransition = { fadeOut(tween(180)) },
                popEnterTransition = { fadeIn(tween(280)) },
                popExitTransition = { fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.96f) },
            ) {
                composable(TabItem.HOME.route) { HomeScreen(bottom, ::open) }
                composable(TabItem.SEARCH.route) { SearchScreen(bottom, ::open) }
                composable(TabItem.TELEGRAM.route) { TelegramScreen(bottom, null) {} }
                composable(TabItem.LIBRARY.route) { LibraryScreen(bottom, ::open) }
                composable(TabItem.SETTINGS.route) { SettingsScreen(bottom) }
                composable("show/{id}", listOf(navArgument("id") { type = NavType.IntType })) {
                    DetailScreen(
                        id = it.arguments!!.getInt("id"),
                        onBack = { nav.popBackStack() },
                        onOpen = { id -> nav.navigate("show/$id") },
                        onPerson = { id -> nav.navigate("person/$id") },
                        onTelegram = { nav.navigate("pick/${it.arguments!!.getInt("id")}") },
                    )
                }
                composable("pick/{id}", listOf(navArgument("id") { type = NavType.IntType })) {
                    TelegramScreen(PaddingValues(bottom = system), it.arguments!!.getInt("id")) { nav.popBackStack() }
                }
                composable("person/{id}", listOf(navArgument("id") { type = NavType.IntType })) {
                    PersonScreen(
                        id = it.arguments!!.getInt("id"),
                        onBack = { nav.popBackStack() },
                        onOpen = { id -> nav.navigate("show/$id") },
                    )
                }
            }
            AnimatedVisibility(
                visible = TabItem.entries.any { it.route == route },
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically { it },
                exit = slideOutVertically { it },
            ) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    TabItem.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, null) },
                            label = { Text(tab.title) },
                        )
                    }
                }
            }
        }
    }
}
