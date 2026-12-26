package com.freelist.feature.profile.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddLink
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.freelist.domain.model.InstalledPlugin
import com.freelist.domain.model.RssFeed

/** 独立的内容源管理页（保留给旧的二级入口；设置内已并入「账号和内容」的内容源分段） */
@Composable
internal fun ContentManagementScreen(
    onBack: () -> Unit,
    viewModel: ContentManagementViewModel = hiltViewModel()
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        SettingsTopBar(title = "内容源", onBack = onBack)
        ContentManagementBody(
            viewModel = viewModel,
            modifier = Modifier.weight(1f)
        )
    }
}

/** 内容源管理主体：RSS / Atom / OPML / JSON 插件导入与已导入列表 */
@Composable
internal fun ContentManagementBody(
    viewModel: ContentManagementViewModel = hiltViewModel(),
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    var showAddDialog by remember { mutableStateOf(false) }
    var showPluginDialog by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf("") }

    val openDocument = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull()
        if (bytes == null || bytes.isEmpty()) {
            viewModel.reportError("读取所选文件失败，请确认文件可访问")
        } else if (pendingAction == "plugin") {
            val displayName = runCatching { uri.lastPathSegment?.substringAfterLast('/') }.getOrNull()
            viewModel.importPluginBytes(bytes, displayName)
        } else {
            val content = String(bytes, Charsets.UTF_8)
            if (content.isBlank()) viewModel.reportError("读取所选文件失败，请确认文件可访问")
            else viewModel.importOpml(content)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(top = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "导入 RSS / Atom 订阅、OPML 列表、ShunSources ZIP 插件或 JSON 插件后，它们会作为「其他来源」内容源，在发现页与喜马拉雅、哔哩哔哩并列可选。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        SettingsSectionHeader(title = "添加内容源")
        SettingsCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = { showAddDialog = true },
                    enabled = !state.isBusy,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.AddLink, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("添加 RSS / Atom 链接")
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            pendingAction = "opml"
                            openDocument.launch(arrayOf("*/*"))
                        },
                        enabled = !state.isBusy,
                        modifier = Modifier.weight(1f)
                    ) { Text("导入 OPML") }
                    OutlinedButton(
                        onClick = { showPluginDialog = true },
                        enabled = !state.isBusy,
                        modifier = Modifier.weight(1f)
                    ) { Text("导入插件") }
                }
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "插件支持 ShunSources 的 ZIP 包（manifest.json + JS 听书源脚本，如 Sources-v5.7.zip），可输入插件链接或选择本地 ZIP 文件导入；也兼容旧的 JSON feeds 插件。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
                if (state.isBusy) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.size(8.dp))
                        Text("正在处理内容源…", style = MaterialTheme.typography.bodyMedium)
                    }
                }
                SettingsMessageBanner(message = state.message, isError = state.isError)
            }
        }

        if (state.plugins.isNotEmpty()) {
            SettingsSectionHeader(
                title = "已导入的插件",
                subtitle = "共 ${state.plugins.size} 个插件 · ${state.plugins.sumOf { it.sourceCount }} 个听书源"
            )
            state.plugins.forEach { plugin ->
                PluginCard(
                    plugin = plugin,
                    busy = state.isBusy,
                    onRemove = { viewModel.removePlugin(plugin) }
                )
            }
        }

        SettingsSectionHeader(
            title = "已导入的内容源",
            subtitle = if (state.feeds.isEmpty()) "暂无内容源" else "共 ${state.feeds.size} 个订阅源"
        )

        if (state.feeds.isEmpty()) {
            SettingsCard {
                Text(
                    text = "还没有导入任何内容源。添加 RSS 链接，或从文件导入 OPML / 插件后，回到「发现」切换到「其他来源」即可浏览。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        } else {
            state.feeds.forEach { feed ->
                FeedCard(
                    feed = feed,
                    busy = state.isBusy,
                    onRefresh = { viewModel.refreshFeed(feed.id) },
                    onRemove = { viewModel.removeFeed(feed) }
                )
            }
        }

        Spacer(Modifier.height(16.dp))
    }

    if (showAddDialog) {
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("添加 RSS / Atom 链接") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "输入订阅源地址，例如 https://example.com/feed.xml",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("RSS 链接") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showAddDialog = false
                        viewModel.addFeed(url)
                    },
                    enabled = url.isNotBlank()
                ) { Text("添加") }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) { Text("取消") }
            }
        )
    }

    if (showPluginDialog) {
        var pluginUrl by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPluginDialog = false },
            title = { Text("导入插件") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "输入插件 ZIP 下载地址，例如 https://gitee.com/whykan/ssxz/raw/master/Sources-v5.7.zip；也可以直接选择本地 ZIP 文件。",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = pluginUrl,
                        onValueChange = { pluginUrl = it },
                        label = { Text("插件链接") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPluginDialog = false
                        viewModel.importPluginUrl(pluginUrl)
                    },
                    enabled = pluginUrl.isNotBlank()
                ) { Text("从网址导入") }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            showPluginDialog = false
                            pendingAction = "plugin"
                            openDocument.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/json", "text/plain", "*/*"))
                        }
                    ) { Text("选择 ZIP 文件") }
                    TextButton(onClick = { showPluginDialog = false }) { Text("取消") }
                }
            }
        )
    }
}

@Composable
private fun PluginCard(
    plugin: InstalledPlugin,
    busy: Boolean,
    onRemove: () -> Unit
) {
    SettingsCard {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = {
                SettingsIconBubble(icon = Icons.Rounded.AddLink)
            },
            headlineContent = {
                Text(
                    text = "${plugin.name} v${plugin.version}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2
                )
            },
            supportingContent = {
                Text(
                    text = buildString {
                        append("${plugin.sourceCount} 个听书源")
                        plugin.author?.let { append(" · $it") }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            trailingContent = {
                IconButton(onClick = onRemove, enabled = !busy) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "移除插件${plugin.name}"
                    )
                }
            }
        )
    }
}

@Composable
private fun FeedCard(
    feed: RssFeed,
    busy: Boolean,
    onRefresh: () -> Unit,
    onRemove: () -> Unit
) {
    SettingsCard {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            leadingContent = {
                SettingsIconBubble(icon = Icons.Rounded.AddLink)
            },
            headlineContent = {
                Text(
                    text = feed.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2
                )
            },
            supportingContent = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "${feed.itemCount} 集 · ${feed.pluginName ?: "RSS"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = feed.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            },
            trailingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onRefresh, enabled = !busy) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "刷新${feed.title}")
                    }
                    IconButton(onClick = onRemove, enabled = !busy) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "移除${feed.title}",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        )
    }
}
