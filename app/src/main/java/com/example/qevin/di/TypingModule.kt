package com.example.qevin.di

import com.example.qevin.data.repository.RealtimeTypingRepository
import com.example.qevin.domain.repository.TypingRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class TypingModule {

    @Binds
    @Singleton
    abstract fun bindTypingRepository(
        impl: RealtimeTypingRepository
    ): TypingRepository
}