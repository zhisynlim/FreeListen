package com.freelist.app.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.freelist.domain.model.ThemeColorOption

/**
 * 由种子色生成一套完整的 Material 3 配色（接近 M3 基调色板 Tonal Palette 的明度关系）。
 * 用于关闭动态取色（或系统低于 Android 12）时，按用户选择的「主题色」生成 light / dark 两套 ColorScheme。
 */
/** HSL → 不透明 ARGB（避免依赖 android.graphics.Color 中不存在的 HSL 接口） */
private fun hslToArgb(hue: Float, saturation: Float, lightness: Float): Int {
    val c = (1f - kotlin.math.abs(2f * lightness - 1f)) * saturation
    val hp = (((hue % 360f) + 360f) % 360f) / 60f
    val x = c * (1f - kotlin.math.abs(hp % 2f - 1f))
    val (r1, g1, b1) = when {
        hp < 1f -> Triple(c, x, 0f)
        hp < 2f -> Triple(x, c, 0f)
        hp < 3f -> Triple(0f, c, x)
        hp < 4f -> Triple(0f, x, c)
        hp < 5f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val m = lightness - c / 2f
    val r = ((r1 + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
    val g = ((g1 + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
    val b = ((b1 + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}

private fun buildSchemeFromSeed(seedArgb: Long, dark: Boolean): ColorScheme {
    val seed = seedArgb.toInt()
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(seed or 0xFF000000.toInt(), hsv)
    val hue = hsv[0]
    val seedSat = hsv[1].coerceIn(0.18f, 0.85f)
    val tertiaryHue = (hue + 60f) % 360f
    val neutralHue = (hue + 8f) % 360f

    fun c(h: Float, s: Float, l: Float): Color =
        Color(hslToArgb(h, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f)))

    return if (!dark) {
        val primary = c(hue, seedSat * 0.82f, 0.38f)
        val primaryContainer = c(hue, seedSat * 0.72f, 0.90f)
        val secondary = c(hue, seedSat * 0.34f, 0.40f)
        val secondaryContainer = c(hue, seedSat * 0.38f, 0.90f)
        val tertiary = c(tertiaryHue, seedSat * 0.48f, 0.40f)
        val tertiaryContainer = c(tertiaryHue, seedSat * 0.45f, 0.90f)
        lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = primaryContainer,
            onPrimaryContainer = c(hue, seedSat * 0.80f, 0.13f),
            inversePrimary = c(hue, seedSat * 0.75f, 0.80f),
            secondary = secondary,
            onSecondary = Color.White,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = c(hue, seedSat * 0.55f, 0.14f),
            tertiary = tertiary,
            onTertiary = Color.White,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = c(tertiaryHue, seedSat * 0.60f, 0.14f),
            background = c(neutralHue, seedSat * 0.30f, 0.985f),
            onBackground = c(neutralHue, seedSat * 0.22f, 0.11f),
            surface = c(neutralHue, seedSat * 0.30f, 0.985f),
            onSurface = c(neutralHue, seedSat * 0.22f, 0.11f),
            surfaceVariant = c(neutralHue, seedSat * 0.20f, 0.90f),
            onSurfaceVariant = c(neutralHue, seedSat * 0.18f, 0.30f),
            surfaceTint = primary,
            inverseSurface = c(neutralHue, seedSat * 0.18f, 0.20f),
            inverseOnSurface = c(neutralHue, seedSat * 0.15f, 0.95f),
            error = Color(0xFFBA1A1A),
            onError = Color.White,
            errorContainer = Color(0xFFFFDAD6),
            onErrorContainer = Color(0xFF410002),
            outline = c(neutralHue, seedSat * 0.14f, 0.50f),
            outlineVariant = c(neutralHue, seedSat * 0.14f, 0.80f),
            scrim = Color.Black,
            surfaceBright = c(neutralHue, seedSat * 0.28f, 0.99f),
            surfaceDim = c(neutralHue, seedSat * 0.25f, 0.87f),
            surfaceContainerLowest = c(neutralHue, seedSat * 0.28f, 1.0f),
            surfaceContainerLow = c(neutralHue, seedSat * 0.30f, 0.97f),
            surfaceContainer = c(neutralHue, seedSat * 0.30f, 0.95f),
            surfaceContainerHigh = c(neutralHue, seedSat * 0.30f, 0.93f),
            surfaceContainerHighest = c(neutralHue, seedSat * 0.30f, 0.91f)
        )
    } else {
        val primary = c(hue, seedSat * 0.72f, 0.80f)
        val primaryContainer = c(hue, seedSat * 0.62f, 0.30f)
        val secondary = c(hue, seedSat * 0.32f, 0.80f)
        val secondaryContainer = c(hue, seedSat * 0.30f, 0.30f)
        val tertiary = c(tertiaryHue, seedSat * 0.45f, 0.80f)
        val tertiaryContainer = c(tertiaryHue, seedSat * 0.42f, 0.32f)
        darkColorScheme(
            primary = primary,
            onPrimary = c(hue, seedSat * 0.80f, 0.16f),
            primaryContainer = primaryContainer,
            onPrimaryContainer = c(hue, seedSat * 0.70f, 0.92f),
            inversePrimary = c(hue, seedSat * 0.75f, 0.40f),
            secondary = secondary,
            onSecondary = c(hue, seedSat * 0.40f, 0.20f),
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = c(hue, seedSat * 0.50f, 0.92f),
            tertiary = tertiary,
            onTertiary = c(tertiaryHue, seedSat * 0.55f, 0.20f),
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = c(tertiaryHue, seedSat * 0.55f, 0.92f),
            background = c(neutralHue, seedSat * 0.22f, 0.06f),
            onBackground = c(neutralHue, seedSat * 0.15f, 0.92f),
            surface = c(neutralHue, seedSat * 0.22f, 0.06f),
            onSurface = c(neutralHue, seedSat * 0.15f, 0.92f),
            surfaceVariant = c(neutralHue, seedSat * 0.18f, 0.28f),
            onSurfaceVariant = c(neutralHue, seedSat * 0.16f, 0.80f),
            surfaceTint = primary,
            inverseSurface = c(neutralHue, seedSat * 0.15f, 0.90f),
            inverseOnSurface = c(neutralHue, seedSat * 0.20f, 0.16f),
            error = Color(0xFFFFB4AB),
            onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A),
            onErrorContainer = Color(0xFFFFDAD6),
            outline = c(neutralHue, seedSat * 0.14f, 0.58f),
            outlineVariant = c(neutralHue, seedSat * 0.14f, 0.30f),
            scrim = Color.Black,
            surfaceBright = c(neutralHue, seedSat * 0.22f, 0.24f),
            surfaceDim = c(neutralHue, seedSat * 0.22f, 0.06f),
            surfaceContainerLowest = c(neutralHue, seedSat * 0.22f, 0.04f),
            surfaceContainerLow = c(neutralHue, seedSat * 0.22f, 0.10f),
            surfaceContainer = c(neutralHue, seedSat * 0.22f, 0.12f),
            surfaceContainerHigh = c(neutralHue, seedSat * 0.22f, 0.15f),
            surfaceContainerHighest = c(neutralHue, seedSat * 0.22f, 0.18f)
        )
    }
}

/**
 * FreeListening 主题：Material 3 + Material You。
 *
 * - dynamicColor = true 且 Android 12+：跟随系统壁纸动态取色（dynamicLight/DarkColorScheme）
 * - 否则：按用户选择的「主题色」种子生成完整的 M3 ColorScheme（见「设置 → 外观与主题」）
 * - fontSizeScale / uiScale：通过重设 LocalDensity 实现字体大小与界面缩放（设置页实时生效）
 */
@Composable
fun FreeListenTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    themeColor: ThemeColorOption = ThemeColorOption.BRAND,
    fontSizeScale: Float = 1.0f,
    uiScale: Float = 1.0f,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val dynamicSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colorScheme = when {
        dynamicColor && dynamicSupported -> {
            if (darkTheme) dynamicDarkColorScheme(context)
            else dynamicLightColorScheme(context)
        }
        else -> buildSchemeFromSeed(themeColor.seedArgb, darkTheme)
    }

    val baseDensity = LocalDensity.current
    val scaledDensity = Density(
        density = baseDensity.density * uiScale.coerceIn(0.85f, 1.15f),
        fontScale = baseDensity.fontScale * fontSizeScale.coerceIn(0.85f, 1.30f)
    )

    CompositionLocalProvider(LocalDensity provides scaledDensity) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}