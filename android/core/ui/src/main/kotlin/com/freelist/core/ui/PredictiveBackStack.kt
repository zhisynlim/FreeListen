package com.freelist.core.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.coroutines.cancellation.CancellationException

/**
 * 预测性返回页面栈（对齐 Google 原生预测性返回视觉）：
 * - 常规进入：新页面从右侧整屏滑入（不透明，无淡入淡出重影）
 * - 系统返回手势：顶部页面跟随手指向右移动并缩至 0.92、收圆角并抬起阴影，底层页面保持静止
 * - 手势提交 / 点击返回：顶部页面继续向右滑出屏幕，露出完整底层页面，无跳帧
 * 整个过渡不使用 alpha 淡入淡出，避免两个页面半透明叠加的模糊感。
 */
@Composable
fun <T : Any> PredictiveBackStack(
    stack: List<T>,
    onPop: () -> Unit,
    modifier: Modifier = Modifier,
    predictiveBackEnabled: Boolean = stack.size > 1,
    content: @Composable (T) -> Unit
) {
    var visible by remember { mutableStateOf(stack) }
    val enterOffset = remember { Animatable(0f) }
    val backProgress = remember { Animatable(0f) }
    val exitSlide = remember { Animatable(0f) }

    LaunchedEffect(stack) {
        if (stack == visible) return@LaunchedEffect
        val isPush = stack.size > visible.size && stack.take(visible.size) == visible
        val isPop = stack.size < visible.size && stack == visible.take(stack.size)
        when {
            isPush -> {
                backProgress.snapTo(0f)
                exitSlide.snapTo(0f)
                enterOffset.snapTo(1f)
                visible = stack
                enterOffset.animateTo(0f, tween(durationMillis = 300, easing = FastOutSlowInEasing))
            }
            isPop -> {
                if (backProgress.value < 1f) {
                    backProgress.animateTo(1f, tween(durationMillis = 130, easing = FastOutLinearInEasing))
                }
                if (exitSlide.value < 1f) {
                    exitSlide.animateTo(1f, tween(durationMillis = 200, easing = FastOutSlowInEasing))
                }
                visible = stack
                backProgress.snapTo(0f)
                exitSlide.snapTo(0f)
                enterOffset.snapTo(0f)
            }
            else -> {
                visible = stack
                enterOffset.snapTo(0f)
                backProgress.snapTo(0f)
                exitSlide.snapTo(0f)
            }
        }
    }

    if (visible.isNotEmpty()) {
        val settled = stack == visible
        if (settled && predictiveBackEnabled) {
            PredictiveBackHandler { progressFlow ->
                exitSlide.snapTo(0f)
                try {
                    progressFlow.collect { event ->
                        backProgress.snapTo(event.progress.coerceIn(0f, 1f))
                    }
                    // 手势提交：先把页面推至 0.92 卡片态，再整张向右滑出屏幕
                    backProgress.animateTo(1f, tween(durationMillis = 90, easing = FastOutLinearInEasing))
                    exitSlide.animateTo(1f, tween(durationMillis = 180, easing = FastOutSlowInEasing))
                    onPop()
                } catch (cancel: CancellationException) {
                    // 手势取消：卡片弹回原位
                    backProgress.animateTo(
                        0f,
                        spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                }
            }
        }

        Box(modifier = modifier.fillMaxSize()) {
            visible.forEachIndexed { index, page ->
                key(page) {
                    val isTop = index == visible.lastIndex
                    val layerModifier = if (isTop) {
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val p = backProgress.value.coerceIn(0f, 1f)
                                val enter = enterOffset.value.coerceIn(0f, 1f)
                                val exit = exitSlide.value.coerceIn(0f, 1f)
                                // 手势阶段右移 12% 屏宽，提交后叠加整屏滑出
                                translationX = (enter + exit) * size.width + p * size.width * 0.12f
                                val scale = 1f - 0.20f * p
                                scaleX = scale
                                scaleY = scale
                                transformOrigin = TransformOrigin.Center
                                shape = RoundedCornerShape(28.dp * p)
                                clip = p > 0.001f
                                shadowElevation = 14.dp.toPx() * p
                            }
                            .background(MaterialTheme.colorScheme.background)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {}
                            )
                    } else {
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    }
                    Box(modifier = layerModifier) {
                        content(page)
                    }
                }
            }
        }
    }
}

/** 单层全屏页面（详情页 / 二级页）的预测性返回容器 */
@Composable
fun <T : Any> PredictiveBackPage(
    value: T?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit
) {
    PredictiveBackStack(
        stack = listOfNotNull(value),
        onPop = onBack,
        modifier = modifier,
        predictiveBackEnabled = value != null,
        content = content
    )
}
