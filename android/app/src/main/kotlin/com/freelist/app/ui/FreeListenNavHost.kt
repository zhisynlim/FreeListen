package com.freelist.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.freelist.domain.model.AppearanceSettings
import com.freelist.app.BuildConfig
import com.freelist.core.ui.PredictiveBackPage
import com.freelist.common.AppFeedback
import com.freelist.domain.model.BottomNavItem
import com.freelist.domain.model.SourcePlatform
import com.freelist.feature.discover.navigation.DiscoverRoute
import com.freelist.feature.discover.ui.DiscoverScreen
import com.freelist.feature.library.navigation.LibraryRoute
import com.freelist.feature.library.ui.LibraryScreen
import com.freelist.feature.player.ui.MiniPlayerBar
import com.freelist.feature.player.ui.PlayerScreen
import com.freelist.feature.profile.navigation.ProfileRoute
import com.freelist.feature.profile.ui.ProfileScreen

/** 底部导航 Tab 定义 */
private data class BottomTab(
    val item: BottomNavItem,
    val route: String,
    val label: String,
    val icon: ImageVector
)

private fun routeOf(item: BottomNavItem): String = when (item) {
    BottomNavItem.LIBRARY -> LibraryRoute.ROUTE
    BottomNavItem.DISCOVER -> DiscoverRoute.ROUTE
    BottomNavItem.SETTINGS -> ProfileRoute.ROUTE
}

private fun tabOf(item: BottomNavItem): BottomTab = when (item) {
    BottomNavItem.LIBRARY -> BottomTab(item, LibraryRoute.ROUTE, "书架", Icons.Outlined.Bookmark)
    BottomNavItem.DISCOVER -> BottomTab(item, DiscoverRoute.ROUTE, "发现", Icons.Outlined.Explore)
    BottomNavItem.SETTINGS -> BottomTab(item, ProfileRoute.ROUTE, "设置", Icons.Outlined.Settings)
}

/** 底栏三个 Tab 路由：Tab 间切换使用 M3 fade-through（先淡出、再淡入），避免两页半透明叠加 */
private val TAB_ROUTES = setOf(LibraryRoute.ROUTE, DiscoverRoute.ROUTE, ProfileRoute.ROUTE)

private fun AnimatedContentTransitionScope<NavBackStackEntry>.isTabSwitch(): Boolean =
    initialState.destination.route in TAB_ROUTES && targetState.destination.route in TAB_ROUTES

private val tabEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
    fadeIn(tween(220, delayMillis = 90, easing = FastOutSlowInEasing)) +
        scaleIn(tween(220, delayMillis = 90, easing = FastOutSlowInEasing), initialScale = 0.98f)
}
private val tabExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
    fadeOut(tween(90, easing = FastOutSlowInEasing))
}

/** 页面前进：右滑进入、底层保持不透明（不使用淡入淡出） */
private val enterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
    if (isTabSwitch()) tabEnter() else slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it }
}
private val exitTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
    if (isTabSwitch()) tabExit() else ExitTransition.None
}

/** 页面返回：直接采用 Google 预测性返回缩放动效（底层静止不透明 + 顶层缩至 0.80），去掉半透明模糊过渡 */
private val popEnterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
    if (isTabSwitch()) tabEnter() else EnterTransition.None
}
private val popExitTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
    if (isTabSwitch()) {
        tabExit()
    } else {
        scaleOut(
            animationSpec = tween(300, easing = FastOutSlowInEasing),
            targetScale = 0.80f,
            transformOrigin = TransformOrigin.Center
        )
    }
}

/**
 * 导航宿主：底栏（书架 / 发现 / 设置）+ 迷你播放条 + 全屏播放页。
 * 底栏顺序与显隐来自「设置 → 外观与主题 → 底部导航栏」；「设置」入口始终保留。
 * 返回栈为标准 LIFO：关闭播放页回到进入它之前的 Tab，系统返回手势逐级回退。
 */
@Composable
fun FreeListenNavHost(appearance: AppearanceSettings) {
    val navController = rememberNavController()
    val visibleTabs = appearance.navOrder
        .distinct()
        .filter { it == BottomNavItem.SETTINGS || it !in appearance.hiddenTabs }
        .map(::tabOf)
        .ifEmpty { listOf(tabOf(BottomNavItem.SETTINGS)) }

    // 启动默认页：优先用户选择；被隐藏时回退到第一个可见 Tab
    val defaultTab = appearance.defaultTab
        .takeIf { it in visibleTabs.map(BottomTab::item) }
        ?: visibleTabs.first().item
    val startRoute = routeOf(defaultTab)

    val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
    val allTabRoutes = listOf(LibraryRoute.ROUTE, DiscoverRoute.ROUTE, ProfileRoute.ROUTE)
    // 播放页作为根级全屏覆盖层，使用统一的原生预测性返回卡片动效
    var playerOpen by rememberSaveable { mutableStateOf(false) }

    // 记录切换底栏前的上一个 Tab：在任意 Tab 根页面按系统返回，先回到进入该页面前的那个 Tab
    var previousTabRoute by rememberSaveable { mutableStateOf<String?>(null) }

    // 从设置页选择默认分组 / 默认内容源后，携带目标立即跳转对应页面
    var librarySelectionRequest by remember { mutableIntStateOf(0) }
    var librarySelectionGroup by remember { mutableStateOf<String?>(null) }
    var discoverSelectionRequest by remember { mutableIntStateOf(0) }
    var discoverSelectionSource by remember { mutableStateOf(SourcePlatform.XIMALAYA) }

    val navigateToTabRoute: (String) -> Unit = { route ->
        if (currentRoute != route) {
            previousTabRoute = currentRoute
            navController.navigate(route) {
                popUpTo(navController.graph.startDestinationId) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }
    val backTab = previousTabRoute
    BackHandler(
        enabled = !playerOpen &&
            currentRoute in allTabRoutes &&
            backTab != null &&
            backTab != currentRoute
    ) {
        previousTabRoute = null
        navController.navigate(backTab!!) {
            popUpTo(navController.graph.startDestinationId) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val openPlayer: () -> Unit = {
        playerOpen = true
    }

    // 全局轻量提示：替代系统 Toast，屏幕正中央悬浮 M3 深色卡片，自动消失，不贴底部
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        AppFeedback.messages.collect { text -> feedbackMessage = text }
    }
    LaunchedEffect(feedbackMessage) {
        if (feedbackMessage != null) {
            delay(2200L)
            feedbackMessage = null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            bottomBar = {
            Column {
                MiniPlayerBar(onClick = openPlayer)
                NavigationBar {
                    visibleTabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                if (currentRoute != tab.route) previousTabRoute = currentRoute
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.startDestinationId) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = startRoute,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                enterTransition = enterTransition,
                exitTransition = exitTransition,
                popEnterTransition = popEnterTransition,
                popExitTransition = popExitTransition
            ) {
                composable(
                    LibraryRoute.ROUTE,
                    enterTransition = enterTransition,
                    exitTransition = exitTransition,
                    popEnterTransition = popEnterTransition,
                    popExitTransition = popExitTransition
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        LibraryScreen(
                            onOpenPlayer = openPlayer,
                            defaultGroupKey = appearance.defaultGroupId,
                            selectionRequest = librarySelectionRequest,
                            selectionGroupKey = librarySelectionGroup
                        )
                    }
                }
                composable(
                    DiscoverRoute.ROUTE,
                    enterTransition = enterTransition,
                    exitTransition = exitTransition,
                    popEnterTransition = popEnterTransition,
                    popExitTransition = popExitTransition
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        DiscoverScreen(
                            selectionRequest = discoverSelectionRequest,
                            selectionPlatform = discoverSelectionSource
                        )
                    }
                }
                composable(
                    ProfileRoute.ROUTE,
                    enterTransition = enterTransition,
                    exitTransition = exitTransition,
                    popEnterTransition = popEnterTransition,
                    popExitTransition = popExitTransition
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        ProfileScreen(
                            versionName = BuildConfig.VERSION_NAME,
                            onOpenDefaultTab = { tab -> navigateToTabRoute(routeOf(tab)) },
                            onOpenLibraryGroup = { groupId ->
                                librarySelectionGroup = groupId
                                librarySelectionRequest += 1
                                navigateToTabRoute(LibraryRoute.ROUTE)
                            },
                            onOpenDiscoverSource = { platform ->
                                discoverSelectionSource = platform
                                discoverSelectionRequest += 1
                                navigateToTabRoute(DiscoverRoute.ROUTE)
                            }
                        )
                    }
                }
            }
        }

        // 全屏播放页：整页覆盖在底栏之上，返回时按 Google 原生预测性返回卡片动效缩退
        PredictiveBackPage(
            value = if (playerOpen) true else null,
            onBack = { playerOpen = false },
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    // 全屏覆盖层脱离了 Scaffold 的 innerPadding，需自行避开状态栏与导航栏，
                    // 否则顶栏会顶到状态栏下方、页面整体看起来上移
                    .systemBarsPadding()
            ) {
                PlayerScreen(onBack = { playerOpen = false })
            }
        }

        feedbackMessage?.let { message ->
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.inverseSurface,
                    contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    shadowElevation = 8.dp
                ) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp)
                    )
                }
            }
        }
    }
}
