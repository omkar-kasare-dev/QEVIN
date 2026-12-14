package com.example.qevin.di

import com.example.qevin.data.repository.HiddenMessageRepositoryImpl
import com.example.qevin.domain.repository.HiddenMessageRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class HiddenMessageRepositoryModule {

    @Binds
    abstract fun bindHiddenMessageRepository(
        impl: HiddenMessageRepositoryImpl
    ): HiddenMessageRepository
}