package com.example.qevin.di

import com.example.qevin.data.repository.RecipientKeyCheckRepositoryImpl
import com.example.qevin.domain.repository.RecipientKeyCheckRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RecipientKeyCheckModule {
    @Binds
    @Singleton
    abstract fun bindRecipientKeyCheckRepository(
        implementation: RecipientKeyCheckRepositoryImpl
    ): RecipientKeyCheckRepository
}