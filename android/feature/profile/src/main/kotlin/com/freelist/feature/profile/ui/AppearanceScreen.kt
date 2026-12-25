package com.freelist.feature.profile.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.freelist.domain.model.AppIconBackground
import com.freelist.domain.model.AppearanceSettings
import com.freelist.domain.model.BottomNavItem
import com.freelist.domain.model.ShelfGroup
import com.freelist.domain.model.SourcePlatform
import com.freelist.domain.model.ThemeColorOption

/** 字体大小档位（倍数） */
private val FONT_SCALE_OPTIONS = listOf(0.9f to "小", 1.0f to "标准", 1.1f to "大", 1.2f to "特大")

/** 启动页时长档位 */
private val SPLASH_DURATION_OPTIONS = listOf(
    200L to "0.2 秒",
    500L to "0.5 秒",
    1000L to "1.0 秒",
    1500L to "1.5 秒",
    2000L to "2 秒"
)

/** 外观与主题设置页 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppearanceScreen(
    appearance: AppearanceSettings,
    shelfGroups: List<ShelfGroup>,
    onBack: () -> Unit,
    onDynamicColorChange: (Boolean) -> Unit,
    onThemeColorSelect: (ThemeColorOption) -> Unit,
    onFontScaleSelect: (Float) -> Unit,
    onTabHiddenChange: (BottomNavItem, Boolean) -> Unit,
    onMoveNavItem: (Int, Int) -> Unit,
    onSplashEnabledChange: (Boolean) -> Unit,
    onSplashDurationSelect: (Long) -> Unit,
    onDefaultTabSelect: (BottomNavItem) -> Unit,
    onDefaultGroupSelect: (String?) -> Unit,
    onDefaultSourceSelect: (SourcePlatform) -> Unit,
    onIconBackgroundSelect: (AppIconBackground) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingsTopBar(title = "外观与主题", onBack = onBack)

        // ------------------------------------------------------------------
        // 动态取色
        // ------------------------------------------------------------------
        SettingsSectionHeader(title = "动态取色", subtitle = "Material You：由系统壁纸生成整套 ColorScheme（Android 12+）")
        SettingsCard {
            SettingsSwitchRow(
                title = "跟随壁纸取色",
                subtitle = if (isDynamicColorSupported) "开启后由系统壁纸自动生成配色；关闭后使用下方选定的主题色"
                else "当前系统低于 Android 12，不支持动态取色，将使用选定主题色",
                checked = isDynamicColorSupported && appearance.dynamicColor,
                onCheckedChange = onDynamicColorChange,
                enabled = isDynamicColorSupported,
                icon = Icons.Rounded.Palette
            )
        }

        // 开启动态取色时隐藏主题色设置，关闭时再显示
        if (!(isDynamicColorSupported && appearance.dynamicColor)) {
            // ------------------------------------------------------------------
            // 主题色
            // ------------------------------------------------------------------
            SettingsSectionHeader(
                title = "主题色",
                subtitle = "关闭动态取色时，由所选种子色生成 Material 3 亮色 / 暗色配色"
            )
            SettingsCard {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        ThemeColorOption.entries.forEach { option ->
                            ThemeColorSwatch(
                                option = option,
                                selected = appearance.themeColor == option,
                                dimmed = isDynamicColorSupported && appearance.dynamicColor,
                                onClick = { onThemeColorSelect(option) }
                            )
                        }
                    }
                }
            }

        }

        // ------------------------------------------------------------------
        // 应用图标背景色（自定义，不随主题色自动变化）
        // ------------------------------------------------------------------
        SettingsSectionHeader(
            title = "应用图标",
            subtitle = "自定义桌面图标背景色，白色耳机与书本图案保持不变"
        )
        SettingsCard {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AppIconBackground.entries.forEach { option ->
                        AppIconColorSwatch(
                            option = option,
                            selected = appearance.iconBackground == option,
                            onClick = { onIconBackgroundSelect(option) }
                        )
                    }
                }
                Text(
                    text = "当前背景色：${appearance.iconBackground.label}。部分桌面启动器会缓存图标，稍等片刻即可更新。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ------------------------------------------------------------------
        // 字体大小
        // ------------------------------------------------------------------
        SettingsSectionHeader(title = "字体大小", subtitle = "调整全局文字显示比例，下方实时预览效果")
        SettingsCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FONT_SCALE_OPTIONS.forEach { (scale, label) ->
                        SettingsOptionChip(
                            label = label,
                            selected = kotlin.math.abs(appearance.fontSizeScale - scale) < 0.01f,
                            onClick = { onFontScaleSelect(scale) }
                        )
                    }
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "听你想听，随心而听",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = "这是字体大小预览",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        // ------------------------------------------------------------------
        // 启动后默认页面（默认 Tab + 书架默认分组 + 发现默认内容源）
        // ------------------------------------------------------------------
        SettingsSectionHeader(
            title = "启动后默认页面",
            subtitle = "打开应用时首先进入的页面，可精确到书架分组与发现内容源"
        )
        SettingsCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "默认页面",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BottomNavItem.entries.forEach { item ->
                        SettingsOptionChip(
                            label = item.label,
                            selected = appearance.defaultTab == item,
                            onClick = { onDefaultTabSelect(item) }
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Text(
                    text = "书架默认打开分组",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val effectiveGroupId = appearance.defaultGroupId
                        ?.takeIf { id -> shelfGroups.any { it.id == id } }
                    SettingsOptionChip(
                        label = "全部",
                        selected = effectiveGroupId == null,
                        onClick = { onDefaultGroupSelect(null) }
                    )
                    shelfGroups.forEach { group ->
                        SettingsOptionChip(
                            label = group.name,
                            selected = effectiveGroupId == group.id,
                            onClick = { onDefaultGroupSelect(group.id) }
                        )
                    }
                }
                if (shelfGroups.isEmpty()) {
                    Text(
                        text = "书架暂无自定义分组，默认打开「全部」",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Text(
                    text = "发现默认打开内容源",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SourcePlatform.entries.forEach { platform ->
                        SettingsOptionChip(
                            label = sourcePlatformLabel(platform),
                            selected = appearance.defaultSourcePlatform == platform,
                            onClick = { onDefaultSourceSelect(platform) }
                        )
                    }
                }
            }
        }

        // ------------------------------------------------------------------
        // 底部导航栏
        // ------------------------------------------------------------------
        SettingsSectionHeader(
            title = "底部导航栏",
            subtitle = "调整顺序与显示状态；「设置」入口始终保留"
        )
        SettingsCard {
            val order = appearance.navOrder
            order.forEachIndexed { index, item ->
                ListItem(
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    leadingContent = {
                        SettingsIconBubble(
                            icon = when (item) {
                                BottomNavItem.LIBRARY -> Icons.Outlined.Bookmark
                                BottomNavItem.DISCOVER -> Icons.Outlined.Explore
                                BottomNavItem.SETTINGS -> Icons.Outlined.Settings
                            }
                        )
                    },
                    headlineContent = {
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                    },
                    supportingContent = if (item == BottomNavItem.SETTINGS) {
                        {
                            Text(
                                text = "始终显示",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else null,
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { onMoveNavItem(index, -1) },
                                enabled = index > 0
                            ) {
                                Icon(Icons.Rounded.ArrowUpward, contentDescription = "上移${item.label}")
                            }
                            IconButton(
                                onClick = { onMoveNavItem(index, 1) },
                                enabled = index < order.lastIndex
                            ) {
                                Icon(Icons.Rounded.ArrowDownward, contentDescription = "下移${item.label}")
                            }
                            Switch(
                                checked = item !in appearance.hiddenTabs,
                                onCheckedChange = { checked -> onTabHiddenChange(item, !checked) },
                                enabled = item != BottomNavItem.SETTINGS
                            )
                        }
                    }
                )
            }
        }

        // ------------------------------------------------------------------
        // 启动页
        // ------------------------------------------------------------------
        SettingsSectionHeader(title = "启动页", subtitle = "启动应用时展示图标、名称与标语")
        SettingsCard {
            SettingsSwitchRow(
                title = "显示启动页",
                checked = appearance.splashEnabled,
                onCheckedChange = onSplashEnabledChange
            )
            if (appearance.splashEnabled) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                ) {
                    SPLASH_DURATION_OPTIONS.forEach { (ms, label) ->
                        SettingsOptionChip(
                            label = label,
                            selected = appearance.splashDurationMs == ms,
                            onClick = { onSplashDurationSelect(ms) }
                        )
                    }
                }
            }
        }


    }
}

private fun sourcePlatformLabel(platform: SourcePlatform): String = when (platform) {
    SourcePlatform.XIMALAYA -> "喜马拉雅"
    SourcePlatform.BILIBILI -> "哔哩哔哩"
    SourcePlatform.OTHER -> "其他来源"
}

@Composable
private fun AppIconColorSwatch(
    option: AppIconBackground,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color(option.argb),
            border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "已选择",
                        tint = Color.White
                    )
                }
            }
        }
        Text(
            text = option.label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun ThemeColorSwatch(
    option: ThemeColorOption,
    selected: Boolean,
    dimmed: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = Color(option.seedArgb),
            border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
            modifier = Modifier.size(48.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "已选择",
                        tint = Color.White
                    )
                }
            }
        }
        Text(
            text = option.label,
            style = MaterialTheme.typography.labelLarge,
            color = if (dimmed) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            textAlign = TextAlign.Center
        )
    }
}
