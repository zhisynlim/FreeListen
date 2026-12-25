package com.freelist.domain.model

/** 第三方平台登录态（仅反映用户是否已自行导入平台凭据，应用不托管账号密码） */
data class PlatformCredentialState(
    val loggedIn: Boolean,
    val uid: String? = null
)

/** 听时余额（喜马拉雅「听时」：免费收听付费内容所需的时长配额） */
data class ListenQuota(
    val remainingSeconds: Long,
    val newDevice: Boolean,
    val checkedAt: Long
)

/** 听时奖励接口（queryVipDurationTask / rewardDuration）的执行结果 */
data class RewardTaskResult(
    val successful: Boolean,
    val message: String,
    val remainingSeconds: Long? = null
)