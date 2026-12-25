package com.freelist.common

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/**
 * 全局轻量提示总线：替代系统 Toast，由应用根导航宿主在屏幕正中央以 M3 浮层卡片展示。
 * 纯 Kotlin 事件流，不依赖 Android Context，所有 feature 模块均可发送。
 */
object AppFeedback {
    private val _messages = MutableSharedFlow<String>(
        extraBufferCapacity = 16,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    fun show(message: String) {
        if (message.isBlank()) return
        _messages.tryEmit(message)
    }
}
