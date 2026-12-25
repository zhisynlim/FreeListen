package com.freelist.feature.profile.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.freelist.domain.model.PlaybackPreferences

/** 节目列表分段范围 N 可选档位 */
private val RANGE_SIZE_OPTIONS = listOf(50, 100, 250, 500)

/** 预缓存后面几集 */
private val PRECACHE_NEXT_OPTIONS = listOf(0 to "关闭", 1 to "1 集", 2 to "2 集", 3 to "3 集", 5 to "5 集", 10 to "10 集")

/** 首次预缓存延迟 */
private val PRECACHE_DELAY_OPTIONS = listOf(
    0 to "立即",
    1 to "1 分钟",
    2 to "2 分钟",
    3 to "3 分钟",
    5 to "5 分钟"
)

/** 最大缓存上限（MB，0 表示不限制） */
private val CACHE_LIMIT_OPTIONS = listOf(
    0L to "不限制",
    500L to "500 MB",
    1024L to "1 GB",
    2048L to "2 GB",
    5120L to "5 GB",
    10240L to "10 GB"
)

/**
 * 播放设置页（「设置 → 播放设置」进入）：
 * 首页只保留三个二级入口（快退 / 快进、节目列表分段、缓存与下载），
 * 与设置首页一样采用 M3 列表入口；具体数值在各自的底部二级面板中调整。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerSettingsScreen(
    preferences: PlaybackPreferences,
    onBack: () -> Unit,
    onSetRewindSeconds: (Int) -> Unit,
    onSetForwardSeconds: (Int) -> Unit,
    onSetPlaylistRangeSize: (Int) -> Unit,
    onSetPrecacheNextCount: (Int) -> Unit,
    onSetPrecacheDelayMinutes: (Int) -> Unit,
    onSetPrecacheWifiOnly: (Boolean) -> Unit,
    onSetPrecacheShelfOnly: (Boolean) -> Unit,
    onSetPrecacheKeep: (Boolean) -> Unit,
    cacheViewModel: ContentManagementViewModel = hiltViewModel()
) {
    var showSeekSheet by remember { mutableStateOf(false) }
    var showRangeSheet by remember { mutableStateOf(false) }
    var showPrecacheSheet by remember { mutableStateOf(false) }
    var showCustomRangeDialog by remember { mutableStateOf(false) }
    var customRangeText by remember { mutableStateOf(preferences.playlistRangeSize.toString()) }
    val cacheState by cacheViewModel.uiState.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SettingsTopBar(title = "播放设置", onBack = onBack)

        SettingsSectionHeader(
            title = "播放选项",
            subtitle = "点击进入二级页面调整具体数值"
        )
        SettingsCard {
            Column {
                SettingsEntryRow(
                    icon = Icons.Rounded.FastRewind,
                    title = "快退 / 快进",
                    subtitle = "快退 ${preferences.rewindSeconds} 秒 · 快进 ${preferences.forwardSeconds} 秒",
                    onClick = { showSeekSheet = true }
                )
                SettingsDivider()
                SettingsEntryRow(
                    icon = Icons.Rounded.QueueMusic,
                    title = "节目列表分段",
                    subtitle = "每段 ${preferences.playlistRangeSize} 集 · 支持自定义 5–500 集",
                    onClick = { showRangeSheet = true }
                )
                SettingsDivider()
                SettingsEntryRow(
                    icon = Icons.Rounded.DownloadForOffline,
                    title = "缓存与下载",
                    subtitle = precacheSummary(preferences, cacheState),
                    onClick = { showPrecacheSheet = true }
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }

    if (showSeekSheet) {
        SeekSettingsSheet(
            preferences = preferences,
            onSetRewindSeconds = onSetRewindSeconds,
            onSetForwardSeconds = onSetForwardSeconds,
            onDone = { showSeekSheet = false }
        )
    }

    if (showRangeSheet) {
        RangeSettingsSheet(
            preferences = preferences,
            onSetPlaylistRangeSize = onSetPlaylistRangeSize,
            onRequestCustom = {
                customRangeText = preferences.playlistRangeSize.toString()
                showCustomRangeDialog = true
            },
            onDone = { showRangeSheet = false }
        )
    }

    if (showPrecacheSheet) {
        ModalBottomSheet(
            onDismissRequest = {
                showPrecacheSheet = false
                cacheViewModel.consumeMessage()
            },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            PrecacheSheetContent(
                preferences = preferences,
                cacheState = cacheState,
                onSetPrecacheNextCount = onSetPrecacheNextCount,
                onSetPrecacheDelayMinutes = onSetPrecacheDelayMinutes,
                onSetPrecacheWifiOnly = onSetPrecacheWifiOnly,
                onSetPrecacheShelfOnly = onSetPrecacheShelfOnly,
                onSetPrecacheKeep = onSetPrecacheKeep,
                onSetMaxCacheMb = cacheViewModel::setMaxCacheMb,
                onClearCache = cacheViewModel::clearCache,
                onDone = {
                    showPrecacheSheet = false
                    cacheViewModel.consumeMessage()
                }
            )
        }
    }

    if (showCustomRangeDialog) {
        val customValue = customRangeText.toIntOrNull()
        AlertDialog(
            onDismissRequest = { showCustomRangeDialog = false },
            title = { Text("自定义每段集数", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = customRangeText,
                    onValueChange = { value -> customRangeText = value.filter(Char::isDigit).take(3) },
                    singleLine = true,
                    label = { Text("每段集数") },
                    supportingText = { Text("可输入 5–500，详情页将按此数量生成范围") },
                    isError = customValue == null || customValue !in 5..500,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (customValue != null) onSetPlaylistRangeSize(customValue)
                        showCustomRangeDialog = false
                    },
                    enabled = customValue != null && customValue in 5..500
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomRangeDialog = false }) { Text("取消") }
            }
        )
    }
}

/**
 * 播放设置二级面板统一容器：标题 / 说明 / 内容 / 右下角「完成」，
 * 排版与「预缓存」面板保持一致。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PlayerSettingSheet(
    title: String,
    description: String,
    onDone: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDone,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
            Spacer(Modifier.height(18.dp))
            content()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDone) {
                    Text(
                        text = "完成",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

/** 二级面板：快退 / 快进秒数（范围 1–600 秒，支持 ±1 秒与手动输入） */
@Composable
private fun SeekSettingsSheet(
    preferences: PlaybackPreferences,
    onSetRewindSeconds: (Int) -> Unit,
    onSetForwardSeconds: (Int) -> Unit,
    onDone: () -> Unit
) {
    PlayerSettingSheet(
        title = "快退 / 快进",
        description = "播放页主控两侧按钮的跳转秒数，范围 1–600 秒，可手动输入",
        onDone = onDone
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            ManualSecondsField(
                label = "快退秒数",
                seconds = preferences.rewindSeconds,
                range = 1..600,
                onSelectSeconds = onSetRewindSeconds
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ManualSecondsField(
                label = "快进秒数",
                seconds = preferences.forwardSeconds,
                range = 1..600,
                onSelectSeconds = onSetForwardSeconds
            )
        }
    }
}

/** 二级面板：节目列表分段大小 N（50 / 100 / 250 / 500 档位 + 自定义） */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RangeSettingsSheet(
    preferences: PlaybackPreferences,
    onSetPlaylistRangeSize: (Int) -> Unit,
    onRequestCustom: () -> Unit,
    onDone: () -> Unit
) {
    PlayerSettingSheet(
        title = "节目列表分段",
        description = "详情页与多选下载按每 N 集分段（1–N、N+1–2N…），支持自定义",
        onDone = onDone
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ChipsSettingRow(
                label = "每段集数 N",
                options = RANGE_SIZE_OPTIONS,
                selected = preferences.playlistRangeSize,
                unit = " 集",
                onSelect = onSetPlaylistRangeSize
            )
            FilledTonalButton(
                onClick = onRequestCustom,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.size(8.dp))
                Text("自定义每段集数（5–500）")
            }
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "当前分段：" + rangePreview(preferences.playlistRangeSize),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }
    }
}

private fun precacheSummary(
    preferences: PlaybackPreferences,
    cacheState: ContentManagementUiState
): String {
    val nextLabel = if (preferences.precacheNextCount <= 0) "预缓存关闭"
    else "缓存后面 ${preferences.precacheNextCount} 集"
    val limit = cacheLimitLabel(cacheState.maxCacheMb)
    return "$nextLabel · 已用 ${formatCacheSize(cacheState.cacheBytes)} · 上限 $limit"
}

private fun cacheLimitLabel(mb: Long): String = when {
    mb <= 0L -> "不限制"
    mb >= 1024L && mb % 1024L == 0L -> "${mb / 1024} GB"
    else -> "$mb MB"
}

/** 预缓存底部面板：参考 M3 Bottom Sheet，包含章节数量、延迟、三个开关、缓存上限与清理 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PrecacheSheetContent(
    preferences: PlaybackPreferences,
    cacheState: ContentManagementUiState,
    onSetPrecacheNextCount: (Int) -> Unit,
    onSetPrecacheDelayMinutes: (Int) -> Unit,
    onSetPrecacheWifiOnly: (Boolean) -> Unit,
    onSetPrecacheShelfOnly: (Boolean) -> Unit,
    onSetPrecacheKeep: (Boolean) -> Unit,
    onSetMaxCacheMb: (Long) -> Unit,
    onClearCache: () -> Unit,
    onDone: () -> Unit
) {
    var showClearCacheConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp)
    ) {
        Text(
            text = "预缓存",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "播放时提前下好本集和后面几集，网络不好也不卡",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp)
        )

        // 缓存后面几集
        Text(
            text = "缓存后面几集",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 22.dp)
        )
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PRECACHE_NEXT_OPTIONS.forEach { (count, label) ->
                SettingsOptionChip(
                    label = label,
                    selected = preferences.precacheNextCount == count,
                    onClick = { onSetPrecacheNextCount(count) }
                )
            }
        }

        // 首次预缓存延迟
        Text(
            text = "首次预缓存延迟",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(top = 22.dp)
        )
        Text(
            text = "切到新书后累计播放满该时长再开始缓存，方便试听选书",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PRECACHE_DELAY_OPTIONS.forEach { (minutes, label) ->
                SettingsOptionChip(
                    label = label,
                    selected = preferences.precacheDelayMinutes == minutes,
                    onClick = { onSetPrecacheDelayMinutes(minutes) }
                )
            }
        }

        // 三个开关
        Column(modifier = Modifier.padding(top = 16.dp)) {
            PrecacheSwitchRow(
                title = "只在 Wi-Fi 下预缓存",
                subtitle = "用手机流量时不提前下载",
                checked = preferences.precacheWifiOnly,
                onCheckedChange = onSetPrecacheWifiOnly
            )
            PrecacheSwitchRow(
                title = "仅预缓存书架作品",
                subtitle = "只自动下载已加入书架的作品",
                checked = preferences.precacheShelfOnly,
                onCheckedChange = onSetPrecacheShelfOnly
            )
            PrecacheSwitchRow(
                title = "保留预缓存",
                subtitle = "听过去的不自动删除，可设缓存上限；不影响手动下载",
                checked = preferences.precacheKeep,
                onCheckedChange = onSetPrecacheKeep
            )
        }

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)
        )

        // 最大缓存大小
        Text(
            text = "最大缓存大小",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "预缓存超出上限后自动删除最早缓存，不影响手动下载",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CACHE_LIMIT_OPTIONS.forEach { (mb, label) ->
                SettingsOptionChip(
                    label = label,
                    selected = cacheState.maxCacheMb == mb,
                    onClick = { onSetMaxCacheMb(mb) }
                )
            }
        }

        Text(
            text = "已用 ${formatCacheSize(cacheState.cacheBytes)} · 已下载 ${cacheState.cacheCount} 集",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 14.dp)
        )
        OutlinedButton(
            onClick = { showClearCacheConfirm = true },
            enabled = !cacheState.isBusy && cacheState.cacheCount > 0,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp)
        ) {
            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text("清理缓存（${formatCacheSize(cacheState.cacheBytes)}）")
        }
        if (!cacheState.message.isNullOrBlank()) {
            SettingsMessageBanner(
                message = cacheState.message,
                isError = cacheState.isError,
                modifier = Modifier.padding(top = 12.dp)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onDone) {
                Text(
                    text = "完成",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }

    if (showClearCacheConfirm) {
        AlertDialog(
            onDismissRequest = { showClearCacheConfirm = false },
            title = { Text("清理缓存？", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text("将删除全部已下载的音频（共 ${cacheState.cacheCount} 集，占用 ${formatCacheSize(cacheState.cacheBytes)}），之后需要重新下载。")
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearCacheConfirm = false
                    onClearCache()
                }) { Text("清理") }
            },
            dismissButton = {
                TextButton(onClick = { showClearCacheConfirm = false }) { Text("取消") }
            }
        )
    }
}

/** 预缓存面板内的开关行（不使用 ListItem 默认缩进，贴近参考图版式） */
@Composable
private fun PrecacheSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** 秒数手动输入：卡片内统一标题层级 + 居中数字框 + ±1 秒步进按钮 */
@Composable
private fun ManualSecondsField(
    label: String,
    seconds: Int,
    range: IntRange,
    onSelectSeconds: (Int) -> Unit
) {
    var text by remember { mutableStateOf(seconds.toString()) }
    LaunchedEffect(seconds) {
        if (text.toIntOrNull() != seconds) text = seconds.toString()
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalIconButton(
                onClick = {
                    val next = (seconds - 1).coerceIn(range.first, range.last)
                    text = next.toString()
                    onSelectSeconds(next)
                },
                enabled = seconds > range.first,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = "减少 1 秒")
            }
            val parsed = text.toIntOrNull()
            val invalid = text.isNotEmpty() && (parsed == null || parsed !in range)
            OutlinedTextField(
                value = text,
                onValueChange = { raw: String ->
                    val digits = raw.filter(Char::isDigit).take(3)
                    text = digits
                    digits.toIntOrNull()?.takeIf { it in range }?.let(onSelectSeconds)
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge.copy(
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                shape = RoundedCornerShape(16.dp),
                isError = invalid,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .width(104.dp)
                    .onFocusChanged { state ->
                        if (!state.isFocused) {
                            val value = text.toIntOrNull()
                            if (value == null || value !in range) text = seconds.toString()
                        }
                    }
            )
            Text(
                text = "秒",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FilledTonalIconButton(
                onClick = {
                    val next = (seconds + 1).coerceIn(range.first, range.last)
                    text = next.toString()
                    onSelectSeconds(next)
                },
                enabled = seconds < range.last,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "增加 1 秒")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipsSettingRow(
    label: String,
    options: List<Int>,
    selected: Int,
    unit: String,
    onSelect: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(8.dp))
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { option ->
                SettingsOptionChip(
                    label = "$option$unit",
                    selected = option == selected,
                    onClick = { onSelect(option) }
                )
            }
        }
    }
}

private fun rangePreview(n: Int): String {
    val size = n.coerceAtLeast(1)
    return "1-$size、${size + 1}-${size * 2}、${size * 2 + 1}-${size * 3}…"
}