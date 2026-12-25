package com.freelist.player.di

import com.freelist.player.controller.ExoPlayerController
import com.freelist.player.controller.PlayerController
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class PlayerModule {

    @Binds
    @Singleton
    abstract fun bindController(impl: ExoPlayerController): PlayerController
}
