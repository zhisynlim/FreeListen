package com.freelist.core.network.ximalaya

/** 喜马拉雅专辑（节目 / 有声书） */
data class XmAlbum(
    val id: String,
    val title: String,
    val author: String,
    val coverUrl: String?,
    val description: String,
    val trackCount: Int,
    val playCount: Long,
    val category: String?,
    val isPaid: Boolean,
    /** 是否完结（接口 isFinished） */
    val isFinished: Boolean? = null
)

/** 喜马拉雅声音（单集） */
data class XmTrack(
    val id: String,
    val albumId: String,
    val title: String,
    val durationSeconds: Long,
    val playUrl32: String?,
    val playUrl64: String?,
    val coverUrl: String?,
    val createdAt: Long?,
    val isPaid: Boolean,
    /** 官方集数/排序序号，听书顺序按此升序排列 */
    val orderNo: Int? = null,
    /** 当前登录态是否已获得完整播放授权（公开接口未登录时通常为 false / null） */
    val isAuthorized: Boolean? = null,
    val isPreview: Boolean = false,
    val isTrial: Boolean = false,
    /** 按音质优先级整理后的候选播放地址（playUrlList / playUrl64 / playUrl32） */
    val playUrls: List<String> = emptyList()
)

/** 专辑声音分页 */
data class XmTrackPage(
    val pageId: Int,
    val totalCount: Int,
    val maxPageId: Int,
    val tracks: List<XmTrack>
)

/** 听时余额（[XimalayaApi.queryListenQuota]） */
data class XmQuota(
    val remainingSeconds: Long,
    val newDevice: Boolean
)

/**
 * 听时奖励接口结果（queryVipDurationTask / rewardDuration）。
 * 官方接口字段随版本变化，保留原始 message 便于界面直接提示。
 */
data class XmWelfareResult(
    val successful: Boolean,
    val message: String,
    val remainingSeconds: Long? = null
)