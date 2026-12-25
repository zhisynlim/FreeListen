package com.freelist.feature.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import coil.compose.AsyncImage
import com.freelist.domain.repository.LibraryRepository
import com.freelist.player.controller.PlayerController
import com.freelist.player.model.PlayerState
import com.freelist.player.model.PlayerUiState
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MiniPlayerViewModel @Inject constructor(
    private val playerController: PlayerController,
    private val libraryRepository: LibraryRepository
) : ViewModel() {

    val state: StateFlow<PlayerUiState> = playerController.state

    private var lastRecordedItemId: String? = null

    init {
        viewModelScope.launch {
            playerController.state
                .map { it.currentItem }
                .distinctUntilChanged { old, new -> old?.id == new?.id }
                .collect { item ->
                    if (item != null && item.id != lastRecordedItemId) {
                        lastRecordedItemId = item.id
                        runCatching { libraryRepository.recordRecentPlay(item) }
                    }
                }
        }
    }

    fun togglePlayPause() = playerController.togglePlayPause()

    fun next() = playerController.next()
}

/**
 * 迷你播放条：显示在主界面底栏上方，点击进入全屏播放页。
 * 结构：封面 / 标题 / 播放控制一行，下方紧贴一条 Material 3 Expressive 波浪进度条（位于播放栏与底栏之间）。
 * 没有正在播放的条目时不渲染任何内容。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MiniPlayerBar(
    onClick: () -> Unit,
    viewModel: MiniPlayerViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val item = state.currentItem ?: return

    Surface(
        tonalElevation = 3.dp,
        shadowElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    val cover = item.coverUrl
                    if (cover.isNullOrBlank()) {
                        Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(22.dp))
                    } else {
                        AsyncImage(
                            model = cover,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = when (state.state) {
                        PlayerState.ERROR -> "播放出错，点击查看"
                        PlayerState.BUFFERING, PlayerState.LOADING -> "缓冲中…"
                        PlayerState.PLAYING -> item.collectionTitle ?: item.author ?: "正在播放"
                        PlayerState.PAUSED -> listOfNotNull("已暂停", item.collectionTitle).joinToString(" · ")
                        else -> item.collectionTitle ?: item.author ?: ""
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = viewModel::togglePlayPause) {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (state.isPlaying) "暂停" else "播放"
                    )
                }
                IconButton(onClick = viewModel::next, enabled = state.canSkipNext) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = "下一集")
                }
            }
            // 进度条：位于播放栏行与底部导航栏之间，采用安卓原生 Material 3 波浪进度条
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                LinearWavyProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    amplitude = { 1f },
                    wavelength = 24.dp,
                    // 暂停时波浪静止，恢复播放后恢复波动
                    waveSpeed = if (state.isPlaying) 24.dp else 0.dp,
                    gapSize = 4.dp,
                    // 去掉进度条末端的停止圆点
                    stopSize = 0.dp
                )
            }
        }
    }
}