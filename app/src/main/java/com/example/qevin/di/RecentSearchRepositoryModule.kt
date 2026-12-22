package com.example.qevin.di

import com.example.qevin.data.repository.RecentSearchRepositoryImpl
import com.example.qevin.domain.repository.RecentSearchRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RecentSearchRepositoryModule {
    @Binds
    @Singleton
    abstract fun bindRecentSearchRepository(
        implementation: RecentSearchRepositoryImpl
    ): RecentSearchRepository
}