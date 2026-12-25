package com.freelist.domain.repository

import com.freelist.domain.model.ContentCollection
import com.freelist.domain.model.PlayableItem

/**
 * 哔哩哔哩（B 站）内容源仓库。
 *
 * 参考第三方听书项目 abts 所验证的公开端点：搜索 / 热门有声 / 视频详情（分P）/ 分P列表 / 取流。
 * 匿名游客即可浏览与收听；内容版权归原平台与作者所有，本应用不存储、不二次分发。
 */
interface BilibiliRepository {

    /** 热门有声内容（按播放量排序，过滤为有声小说 / 评书 / 相声 / 广播剧等） */
    suspend fun hotAudiobooks(): List<ContentCollection>

    /** 关键词搜索有声内容 */
    suspend fun searchAudiobooks(keyword: String): List<ContentCollection>

    /** 视频 / 合集详情（bvid） */
    suspend fun collectionDetail(bvid: String): ContentCollection?

    /** 分P（章节）列表 */
    suspend fun chapters(bvid: String): List<PlayableItem>

    /** 解析某一集（cid）的播放地址；公开内容返回 DASH 音频地址 */
    suspend fun playUrl(bvid: String, cid: String): String?
}
