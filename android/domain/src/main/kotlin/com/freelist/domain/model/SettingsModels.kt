package com.freelist.domain.model

/** 底部导航栏 Tab（顺序与显隐可在「设置 → 外观与主题」调整；设置入口始终保留） */
enum class BottomNavItem(val routeKey: String, val label: String) {
    LIBRARY("library", "书架"),
    DISCOVER("discover", "发现"),
    SETTINGS("settings", "设置");

    companion object {
        val DEFAULT_ORDER: List<BottomNavItem> = listOf(LIBRARY, DISCOVER, SETTINGS)

        fun fromKey(key: String?): BottomNavItem? = entries.firstOrNull { it.routeKey == key }

        /** 把逗号分隔的 key 列表还原为合法顺序（缺失项自动补齐） */
        fun parseOrder(raw: String?): List<BottomNavItem> {
            val parsed = raw.orEmpty().split(',')
                .mapNotNull { fromKey(it.trim()) }
                .distinct()
            return parsed + DEFAULT_ORDER.filter { it !in parsed }
        }

        fun parseSet(raw: String?): Set<BottomNavItem> =
            raw.orEmpty().split(',').mapNotNull { fromKey(it.trim()) }.toSet()
    }
}

/** 主题色预设（dynamicColor 关闭时生效） */
enum class ThemeColorOption(val key: String, val label: String, val seedArgb: Long) {
    BRAND("brand", "经典棕", 0xFF6B4A3F),
    BLUE("blue", "靛蓝", 0xFF3F5AA9),
    INDIGO("indigo", "紫罗兰", 0xFF6750A4),
    TEAL("teal", "青碧", 0xFF00696E),
    GREEN("green", "森林绿", 0xFF2E6B4F),
    ORANGE("orange", "琥珀橙", 0xFF8B5000),
    ROSE("rose", "玫瑰粉", 0xFF9C4146),
    GRAY("gray", "石墨灰", 0xFF5B5D72);

    companion object {
        fun fromKey(key: String?): ThemeColorOption = entries.firstOrNull { it.key == key } ?: BRAND
    }
}

/** 应用图标背景色（M3 色板；白色内部图案保持不变，切换对应 adaptive icon alias） */
enum class AppIconBackground(
    val key: String,
    val label: String,
    val argb: Long,
    val aliasName: String
) {
    BRAND("brand", "经典棕", 0xFF6B4A3F, "com.freelist.app.MainActivityIconBrand"),
    BLUE("blue", "靛蓝", 0xFF3F5AA9, "com.freelist.app.MainActivityIconBlue"),
    INDIGO("indigo", "紫罗兰", 0xFF6750A4, "com.freelist.app.MainActivityIconIndigo"),
    TEAL("teal", "青碧", 0xFF00696E, "com.freelist.app.MainActivityIconTeal"),
    GREEN("green", "森林绿", 0xFF2E6B4F, "com.freelist.app.MainActivityIconGreen"),
    ORANGE("orange", "琥珀橙", 0xFF8B5000, "com.freelist.app.MainActivityIconOrange"),
    ROSE("rose", "玫瑰粉", 0xFF9C4146, "com.freelist.app.MainActivityIconRose"),
    GRAY("gray", "石墨灰", 0xFF5B5D72, "com.freelist.app.MainActivityIconGray");

    companion object {
        val DEFAULT: AppIconBackground = INDIGO
        fun fromKey(key: String?): AppIconBackground =
            entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

/** 外观与主题设置 */
data class AppearanceSettings(
    /** Material You 动态取色（Android 12+） */
    val dynamicColor: Boolean = true,
    /** 主题色预设（动态取色关闭时生效） */
    val themeColor: ThemeColorOption = ThemeColorOption.BRAND,
    /** 字体缩放倍数（0.85 – 1.30） */
    val fontSizeScale: Float = 1.0f,
    /** 界面缩放比例（0.85 – 1.15），默认 85% */
    val uiScale: Float = 1.0f,
    /** 底部导航栏顺序 */
    val navOrder: List<BottomNavItem> = BottomNavItem.DEFAULT_ORDER,
    /** 底部导航栏中隐藏的 Tab（设置入口始终显示） */
    val hiddenTabs: Set<BottomNavItem> = emptySet(),
    /** 启动时是否展示启动页 */
    val splashEnabled: Boolean = true,
    /** 启动页停留时长（毫秒）：0.2s / 0.5s / 1.0s / 1.5s / 2s */
    val splashDurationMs: Long = 1000L,
    /** 启动后默认进入的底部 Tab */
    val defaultTab: BottomNavItem = BottomNavItem.LIBRARY,
    /** 书架默认打开的分组 id；null 表示「全部」 */
    val defaultGroupId: String? = null,
    /** 发现默认打开的内容源 */
    val defaultSourcePlatform: SourcePlatform = SourcePlatform.XIMALAYA,
    /** 桌面应用图标背景色（白色内部图案不变） */
    val iconBackground: AppIconBackground = AppIconBackground.DEFAULT
)