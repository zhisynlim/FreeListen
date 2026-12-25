package com.freelist.core.network.bilibili

/**
 * B 站公开接口端点（参考第三方听书项目 abts 所验证的端点，未拷贝其源码）。
 * 均为网页端公开接口，匿名游客可访问。
 */
internal object BiliEndpoints {
    const val HOME = "https://www.bilibili.com"
    const val BASE = "https://api.bilibili.com"
    const val SEARCH_HOME = "https://search.bilibili.com"

    /** 通用搜索（wbi 签名） */
    const val SEARCH_TYPE = "$BASE/x/web-interface/wbi/search/type"

    /** 视频基本信息（含分P列表） */
    const val VIEW = "$BASE/x/web-interface/view"

    /** 分P列表 */
    const val PAGE_LIST = "$BASE/x/player/pagelist"

    /** 取流（wbi 签名，DASH 音频） */
    const val PLAY_URL = "$BASE/x/player/wbi/playurl"

    /** 拉取 WBI img_key / sub_key 及登录态 */
    const val NAV = "$BASE/x/web-interface/nav"

    /** buvid 激活（gaia 风控闭环） */
    const val ACTIVATE_BUVID = "$BASE/x/internal/gaia-gateway/ExClimbWuzhi"

    /** 网页端 UA（与 B 站 Web 端保持一致） */
    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
}
