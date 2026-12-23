package com.example.qevin.di

import com.example.qevin.data.repository.BlockRepositoryImpl
import com.example.qevin.domain.repository.BlockRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class BlockRepositoryModule {
    @Binds
    @Singleton
    abstract fun bindBlockRepository(
        implementation: BlockRepositoryImpl
    ): BlockRepository
}