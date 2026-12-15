package io.github.ichiro786.nodandroid.ui

import android.os.Build
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import io.github.ichiro786.nodandroid.data.settings.Appearance
import io.github.ichiro786.nodandroid.data.settings.ThemeMode
import io.github.ichiro786.nodandroid.ui.components.FloatingHeader
import io.github.ichiro786.nodandroid.ui.components.FloatingPillNav
import io.github.ichiro786.nodandroid.ui.screens.PlaceholderScreen
import io.github.ichiro786.nodandroid.ui.screens.SettingsScreen
import kotlinx.serialization.Serializable

internal sealed interface NodRoute {
    @Serializable data object Chat : NodRoute
    @Serializable data object Tasks : NodRoute
    @Serializable data object Scheduled : NodRoute
    @Serializable data object Activity : NodRoute
    @Serializable data object More : NodRoute
    @Serializable data object Settings : NodRoute
}

internal enum class NodTab(val title: String, val icon: ImageVector, val route: NodRoute) {
    Chat("Chat", Icons.Default.Email, NodRoute.Chat),
    Tasks("Tasks", Icons.AutoMirrored.Filled.List, NodRoute.Tasks),
    Scheduled("Scheduled", Icons.Default.DateRange, NodRoute.Scheduled),
    Activity("Activity", Icons.Default.Notifications, NodRoute.Activity),
    More("More", Icons.Default.MoreVert, NodRoute.More),
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NodApp(
    appearance: Appearance,
    onThemeModeChange: (ThemeMode) -> Unit,
    onAmoledChange: (Boolean) -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val selected = NodTab.entries.firstOrNull { entry?.destination?.hasRoute(it.route::class) == true }
    val haze = rememberHazeState()
    var working by rememberSaveable { mutableStateOf(false) }
    val openSettings: () -> Unit = { nav.navigate(NodRoute.Settings) { launchSingleTop = true } }
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    val layoutDirection = LocalLayoutDirection.current
    val topSpace by animateDpAsState(
        targetValue = if (working) 130.dp else 92.dp,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "Header clearance",
    )
    // Destination content reads current state even when NavHost keeps the same graph.
    val currentAppearance by rememberUpdatedState(appearance)
    val padding by rememberUpdatedState(
        PaddingValues(
            start = safe.calculateStartPadding(layoutDirection) + 16.dp,
            top = safe.calculateTopPadding() + topSpace,
            end = safe.calculateEndPadding(layoutDirection) + 16.dp,
            bottom = safe.calculateBottomPadding() + 88.dp,
        ),
    )

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        val source = if (Build.VERSION.SDK_INT >= 31) Modifier.hazeSource(haze) else Modifier
        Box(
            Modifier.fillMaxSize().then(source).background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter,
        ) {
            NavHost(navController = nav, startDestination = NodRoute.Chat) {
                composable<NodRoute.Chat> { PlaceholderScreen(NodTab.Chat, padding) }
                composable<NodRoute.Tasks> { PlaceholderScreen(NodTab.Tasks, padding) }
                composable<NodRoute.Scheduled> { PlaceholderScreen(NodTab.Scheduled, padding) }
                composable<NodRoute.Activity> { PlaceholderScreen(NodTab.Activity, padding) }
                composable<NodRoute.More> {
                    PlaceholderScreen(
                        tab = NodTab.More,
                        padding = padding,
                        working = working,
                        onWorkingChange = { working = it },
                        onOpenSettings = openSettings,
                    )
                }
                composable<NodRoute.Settings> {
                    SettingsScreen(
                        appearance = currentAppearance,
                        padding = padding,
                        onThemeModeChange = onThemeModeChange,
                        onAmoledChange = onAmoledChange,
                        onDynamicColorChange = onDynamicColorChange,
                        onBack = { nav.popBackStack() },
                    )
                }
            }
        }

        FloatingHeader(haze, working, openSettings, Modifier.align(Alignment.TopCenter))
        FloatingPillNav(
            hazeState = haze,
            selectedTab = selected,
            onSelectTab = { tab ->
                if (tab != selected) {
                    if (nav.currentDestination?.hasRoute<NodRoute.Settings>() == true) {
                        nav.popBackStack()
                    }
                    nav.navigate(tab.route) {
                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
                )
                .padding(bottom = 12.dp),
        )
    }
}
