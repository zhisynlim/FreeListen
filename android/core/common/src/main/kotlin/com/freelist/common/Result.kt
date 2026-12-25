package com.freelist.common

/** 统一业务结果封装 */
sealed interface Result<out T> {
    data class Success<T>(val data: T) : Result<T>
    data class Failure(val error: AppError) : Result<Nothing>
}

/** 统一业务错误模型 */
sealed class AppError {
    data object NetworkUnavailable : AppError()
    data class HttpError(val code: Int) : AppError()
    data class ParseError(val cause: Throwable) : AppError()
    data class SourceNotFound(val source: String) : AppError()
    data class PlaybackError(val cause: Throwable) : AppError()
    /** 需要用户先完成外部平台授权 / 导入登录信息 */
    data class Unauthorized(val source: String) : AppError()
    /** 外部平台返回的业务错误（如听时余额不足、版权限制） */
    data class Remote(val message: String, val code: Int? = null) : AppError()
    data class Unknown(val cause: Throwable) : AppError()
}

/** 便于界面直接展示的错误文案 */
fun AppError.displayMessage(): String = when (this) {
    is AppError.NetworkUnavailable -> "网络不可用，请检查网络后重试"
    is AppError.HttpError -> "服务返回异常（HTTP $code）"
    is AppError.ParseError -> "数据解析失败，请稍后重试"
    is AppError.SourceNotFound -> "未找到内容源：$source"
    is AppError.PlaybackError -> cause.message ?: "播放失败"
    is AppError.Unauthorized -> "请先导入$source 登录信息"
    is AppError.Remote -> message
    is AppError.Unknown -> cause.message ?: "操作失败，请稍后重试"
}
