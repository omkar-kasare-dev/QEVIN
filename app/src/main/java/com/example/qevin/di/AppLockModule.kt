package com.example.qevin.di

import com.example.qevin.data.repository.AppLockRepositoryImpl
import com.example.qevin.domain.repository.AppLockRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AppLockModule {

    @Binds
    @Singleton
    abstract fun bindAppLock(impl: AppLockRepositoryImpl): AppLockRepository
}