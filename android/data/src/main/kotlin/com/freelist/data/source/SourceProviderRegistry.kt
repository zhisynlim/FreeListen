package com.freelist.data.source

import com.freelist.domain.model.SourceType
import com.freelist.domain.repository.SourceProvider

/**
 * 按来源类型路由到对应 [SourceProvider]。
 * 已注册：外部平台（喜马拉雅）；RSS / 本地导入适配器落地后在此追加。
 */
class SourceProviderRegistry(
    private val providers: Map<SourceType, @JvmSuppressWildcards SourceProvider>
) {

    fun providerFor(type: SourceType): SourceProvider? = providers[type]

    val supportedTypes: Set<SourceType>
        get() = providers.keys
}