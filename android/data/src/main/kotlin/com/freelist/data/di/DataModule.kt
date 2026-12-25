package com.freelist.data.di

import com.freelist.data.account.AccountRepositoryImpl
import com.freelist.data.other.OtherSourcesRepositoryImpl
import com.freelist.data.repository.BookmarkRepositoryImpl
import com.freelist.data.repository.DownloadRepositoryImpl
import com.freelist.data.repository.LibraryRepositoryImpl
import com.freelist.data.settings.AppSettingsRepositoryImpl
import com.freelist.data.sync.SyncRepositoryImpl
import com.freelist.data.source.PlayUrlResolverImpl
import com.freelist.data.source.SourceProviderRegistry
import com.freelist.data.bilibili.BilibiliRepositoryImpl
import com.freelist.data.ximalaya.XimalayaRepositoryImpl
import com.freelist.data.ximalaya.XimalayaSourceProvider
import com.freelist.domain.model.SourceType
import com.freelist.domain.repository.AccountRepository
import com.freelist.domain.repository.AppSettingsRepository
import com.freelist.domain.repository.BilibiliRepository
import com.freelist.domain.repository.BookmarkRepository
import com.freelist.domain.repository.DownloadRepository
import com.freelist.domain.repository.LibraryRepository
import com.freelist.domain.repository.OtherSourcesRepository
import com.freelist.domain.repository.PlayUrlResolver
import com.freelist.domain.repository.SyncRepository
import com.freelist.domain.repository.XimalayaRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds
    @Singleton
    abstract fun bindLibraryRepository(
        impl: LibraryRepositoryImpl
    ): LibraryRepository

    @Binds
    @Singleton
    abstract fun bindXimalayaRepository(
        impl: XimalayaRepositoryImpl
    ): XimalayaRepository

    @Binds
    @Singleton
    abstract fun bindPlayUrlResolver(
        impl: PlayUrlResolverImpl
    ): PlayUrlResolver

    @Binds
    @Singleton
    abstract fun bindBilibiliRepository(
        impl: BilibiliRepositoryImpl
    ): BilibiliRepository

    @Binds
    @Singleton
    abstract fun bindAppSettingsRepository(
        impl: AppSettingsRepositoryImpl
    ): AppSettingsRepository

    @Binds
    @Singleton
    abstract fun bindBookmarkRepository(
        impl: BookmarkRepositoryImpl
    ): BookmarkRepository

    @Binds
    @Singleton
    abstract fun bindDownloadRepository(
        impl: DownloadRepositoryImpl
    ): DownloadRepository

    @Binds
    @Singleton
    abstract fun bindAccountRepository(
        impl: AccountRepositoryImpl
    ): AccountRepository

    @Binds
    @Singleton
    abstract fun bindOtherSourcesRepository(
        impl: OtherSourcesRepositoryImpl
    ): OtherSourcesRepository

    @Binds
    @Singleton
    abstract fun bindSyncRepository(
        impl: SyncRepositoryImpl
    ): SyncRepository

    companion object {

        /** SourceProvider 路由表：当前已接入外部平台（喜马拉雅） */
        @Provides
        @Singleton
        fun provideSourceProviderRegistry(
            ximalayaSourceProvider: XimalayaSourceProvider
        ): SourceProviderRegistry = SourceProviderRegistry(
            providers = mapOf(
                SourceType.EXTERNAL_PLATFORM to ximalayaSourceProvider
            )
        )
    }
}