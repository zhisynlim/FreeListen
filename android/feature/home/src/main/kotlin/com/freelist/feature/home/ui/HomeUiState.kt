package com.freelist.feature.home.ui

import com.freelist.domain.model.PlayableItem

/** 主页 UI 状态（TDD 9.2 统一状态模式） */
sealed interface HomeUiState {
    data object Loading : HomeUiState
    data class Success(val items: List<PlayableItem>) : HomeUiState
    data class Error(val message: String) : HomeUiState
}
