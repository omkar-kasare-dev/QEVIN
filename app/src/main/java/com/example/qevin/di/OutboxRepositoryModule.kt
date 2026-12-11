package com.example.qevin.di

import com.example.qevin.data.repository.OutboxRepositoryImpl
import com.example.qevin.domain.repository.OutboxRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
abstract class OutboxRepositoryModule {

    @Binds
    abstract fun bindOutboxRepository(impl: OutboxRepositoryImpl): OutboxRepository
}