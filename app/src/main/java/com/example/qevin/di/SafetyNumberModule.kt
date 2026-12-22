package com.example.qevin.di

import com.example.qevin.data.repository.SafetyNumberRepositoryImpl
import com.example.qevin.domain.repository.SafetyNumberRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SafetyNumberModule {
    @Binds
    @Singleton
    abstract fun bindSafetyNumberRepository(
        impl: SafetyNumberRepositoryImpl
    ): SafetyNumberRepository
}