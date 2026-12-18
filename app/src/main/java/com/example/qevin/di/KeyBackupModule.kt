package com.example.qevin.di

import com.example.qevin.data.repository.KeyBackupRepositoryImpl
import com.example.qevin.domain.repository.KeyBackupRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class KeyBackupModule {

    @Binds
    @Singleton
    abstract fun bindKeyBackupRepository(impl: KeyBackupRepositoryImpl): KeyBackupRepository
}