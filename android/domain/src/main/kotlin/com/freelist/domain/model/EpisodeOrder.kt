package com.freelist.domain.model

/**
 * 节目单统一听书顺序（正序）：
 * 1. 标题带集数（第 12 集 / 开头编号 / 专辑名+316 等）时，按解析出的集数升序；
 * 2. 标题没有稳定集数时，按发布时间升序（老 → 新）；
 * 3. 两者都不可靠时保持原顺序，避免随机重排。
 *
 * 书籍详情页、播放页节目列表、书架恢复的条目列表都必须经过该归一化，
 * 避免喜马拉雅 / 哔哩哔哩 / RSS 或数据库查询方向不同导致有的书正序、有的倒序。
 */
fun List<PlayableItem>.inListeningOrder(): List<PlayableItem> {
    if (size <= 1) return this
    val numbers = map { episodeNumberFromTitle(it.title) }
    val validCount = numbers.count { it != null }
    val distinctCount = numbers.filterNotNull().distinct().size
    val useEpisodeNumber = validCount * 5 >= size * 4 && distinctCount >= 2
    return when {
        useEpisodeNumber -> withIndex()
            .sortedWith(
                compareBy(
                    { numbers[it.index] ?: Int.MAX_VALUE },
                    { it.value.publishedAt ?: Long.MAX_VALUE },
                    { it.index }
                )
            )
            .map { it.value }

        all { it.publishedAt != null } -> withIndex()
            .sortedWith(compareBy({ it.value.publishedAt }, { it.index }))
            .map { it.value }

        else -> this
    }
}

private val CN_EPISODE_NUMBER = Regex("""第\s*(\d{1,5})\s*[集回章话节期]""")
private val LEADING_NUMBER = Regex("""^\s*(\d{1,5})(?!\d)""")
private val NUMBER_GROUP = Regex("""(?:^|[^\d])(\d{1,5})(?!\d)""")

/** 从节目标题解析集数序号；无法解析返回 null */
fun episodeNumberFromTitle(title: String): Int? {
    val text = title.trim()
    if (text.isEmpty()) return null
    CN_EPISODE_NUMBER.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
    LEADING_NUMBER.find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
    return NUMBER_GROUP.findAll(text)
        .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
        .lastOrNull()
        ?.takeIf { it > 0 }
}
