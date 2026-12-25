package com.freelist.feature.profile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.freelist.core.ui.PredictiveBackStack
import com.freelist.domain.model.AccountPlatform
import com.freelist.domain.model.BottomNavItem
import com.freelist.domain.model.SourcePlatform

private const val PAGE_HOME = "home"
private const val PAGE_ACCOUNT = "account"
private const val PAGE_APPEARANCE = "appearance"
private const val PAGE_SYNC = "sync"
private const val PAGE_ABOUT = "about"
private const val PAGE_PLAYER = "player"
private const val PAGE_LOGIN_PREFIX = "login:"

/**
 * 设置页（原「我的」）：分为 账号和内容 / 外观与主题 / 播放设置 / 数据服务 / 关于 五个部分。
 * 每个部分进入二级界面；二级界面之间用状态切换 + 系统返回键处理，不再嵌套 NavHost。
 */
@Composable
fun ProfileScreen(
    versionName: String,
    onOpenDefaultTab: (BottomNavItem) -> Unit = {},
    onOpenLibraryGroup: (String?) -> Unit = {},
    onOpenDiscoverSource: (SourcePlatform) -> Unit = {},
    settingsViewModel: SettingsViewModel = hiltViewModel(),
    accountViewModel: AccountViewModel = hiltViewModel()
) {
    val ui by settingsViewModel.uiState.collectAsState()
    val accountUi by accountViewModel.uiState.collectAsState()
    // 页面栈：设置首页 → 二级页 →（登录页），返回时整栈支持 Google 预测性返回缩放动效
    var pages by rememberSaveable(
        stateSaver = listSaver<List<String>, String>(
            save = { it },
            restore = { it }
        )
    ) { mutableStateOf(listOf(PAGE_HOME)) }

    val goBack: () -> Unit = {
        pages = if (pages.size > 1) pages.dropLast(1) else pages
    }
    val openPage: (String) -> Unit = { next -> pages = pages + next }

    val renderPage: @Composable (String) -> Unit = { current ->
        when {
            current == PAGE_ACCOUNT -> {
                AccountScreen(
                    state = accountUi,
                    onBack = goBack,
                    onOpenPlatform = { platform ->
                        accountViewModel.consumeMessage()
                        openPage(PAGE_LOGIN_PREFIX + platform.key)
                    }
                )
            }

            current.startsWith(PAGE_LOGIN_PREFIX) -> {
                val platform = AccountPlatform.fromKey(current.removePrefix(PAGE_LOGIN_PREFIX)) ?: AccountPlatform.XIMALAYA
                LoginScreen(
                    platform = platform,
                    state = accountUi,
                    welfare = ui.welfare,
                    viewModel = accountViewModel,
                    onBack = goBack,
                    onQueryQuota = settingsViewModel::queryQuota,
                    onClaimReward = settingsViewModel::claimReward,
                    onQueryTasks = settingsViewModel::queryRewardTasks
                )
            }

            current == PAGE_APPEARANCE -> {
                AppearanceScreen(
                    appearance = ui.appearance,
                    shelfGroups = ui.shelfGroups,
                    onBack = goBack,
                    onDynamicColorChange = settingsViewModel::setDynamicColor,
                    onThemeColorSelect = settingsViewModel::setThemeColor,
                    onFontScaleSelect = settingsViewModel::setFontSizeScale,
                    onTabHiddenChange = settingsViewModel::setTabHidden,
                    onMoveNavItem = settingsViewModel::moveNavItem,
                    onSplashEnabledChange = settingsViewModel::setSplashEnabled,
                    onSplashDurationSelect = settingsViewModel::setSplashDurationMs,
                    onDefaultTabSelect = { tab ->
                        settingsViewModel.setDefaultTab(tab)
                        onOpenDefaultTab(tab)
                    },
                    onDefaultGroupSelect = { groupId ->
                        settingsViewModel.setDefaultGroupId(groupId)
                        onOpenLibraryGroup(groupId)
                    },
                    onDefaultSourceSelect = { platform ->
                        settingsViewModel.setDefaultSourcePlatform(platform)
                        onOpenDiscoverSource(platform)
                    },
                    onIconBackgroundSelect = settingsViewModel::setIconBackground
                )
            }

            current == PAGE_SYNC -> {
                SyncScreen(onBack = goBack)
            }

            current == PAGE_ABOUT -> {
                AboutScreen(onBack = goBack, versionName = versionName)
            }

            current == PAGE_PLAYER -> {
                PlayerSettingsScreen(
                    preferences = ui.playbackPreferences,
                    onBack = goBack,
                    onSetRewindSeconds = settingsViewModel::setRewindSeconds,
                    onSetForwardSeconds = settingsViewModel::setForwardSeconds,
                    onSetPlaylistRangeSize = settingsViewModel::setPlaylistRangeSize,
                    onSetPrecacheNextCount = settingsViewModel::setPrecacheNextCount,
                    onSetPrecacheDelayMinutes = settingsViewModel::setPrecacheDelayMinutes,
                    onSetPrecacheWifiOnly = settingsViewModel::setPrecacheWifiOnly,
                    onSetPrecacheShelfOnly = settingsViewModel::setPrecacheShelfOnly,
                    onSetPrecacheKeep = settingsViewModel::setPrecacheKeep
                )
            }

            else -> {
                SettingsHome(
                    accountUi = accountUi,
                    versionName = versionName,
                    onOpenPage = openPage
                )
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        PredictiveBackStack(
            stack = pages,
            onPop = goBack,
            modifier = Modifier.fillMaxSize()
        ) { current ->
            renderPage(current)
        }
    }
}

@Composable
private fun SettingsHome(
    accountUi: AccountUiState,
    versionName: String,
    onOpenPage: (String) -> Unit
) {
    val loggedInPlatforms = listOf(
        accountUi.ximalaya.takeIf { it.loggedIn }?.platform?.label,
        accountUi.bilibili.takeIf { it.loggedIn }?.platform?.label
    ).filterNotNull()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Spacer(Modifier.height(4.dp))
        // 设置首页总标题（24sp，左对齐，与书架 / 发现大标题风格一致）
        Text(
            text = "设置",
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, lineHeight = 30.sp),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 4.dp)
        )

        // 保持 5 个一级入口平铺、不分组
        SettingsCard {
            Column {
                SettingsEntryRow(
                    icon = Icons.Outlined.AccountCircle,
                    title = "账号和内容",
                    subtitle = if (loggedInPlatforms.isEmpty()) {
                        "登录喜马拉雅 / 哔哩哔哩，管理 RSS、OPML 与插件内容源"
                    } else {
                        "已登录 ${loggedInPlatforms.joinToString("、")} · 管理 RSS、OPML 与插件内容源"
                    },
                    onClick = { onOpenPage(PAGE_ACCOUNT) }
                )
                SettingsDivider()
                SettingsEntryRow(
                    icon = Icons.Outlined.Palette,
                    title = "外观与主题",
                    subtitle = "动态取色 · 主题色 · 图标背景色 · 字体大小 · 底栏 · 启动页",
                    onClick = { onOpenPage(PAGE_APPEARANCE) }
                )
                SettingsDivider()
                SettingsEntryRow(
                    icon = Icons.Outlined.PlayCircle,
                    title = "播放设置",
                    subtitle = "快退 / 快进秒数 · 节目列表分段 · 预缓存与缓存管理",
                    onClick = { onOpenPage(PAGE_PLAYER) }
                )
                SettingsDivider()
                SettingsEntryRow(
                    icon = Icons.Outlined.CloudSync,
                    title = "数据服务",
                    subtitle = "坚果云同步备份与恢复",
                    onClick = { onOpenPage(PAGE_SYNC) }
                )
                SettingsDivider()
                SettingsEntryRow(
                    icon = Icons.Outlined.Info,
                    title = "关于",
                    subtitle = "应用介绍 · 版本与项目地址",
                    onClick = { onOpenPage(PAGE_ABOUT) }
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}
