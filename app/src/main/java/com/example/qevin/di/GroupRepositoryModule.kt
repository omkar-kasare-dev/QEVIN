package com.example.qevin.di

import com.example.qevin.data.repository.GroupRepositoryImpl
import com.example.qevin.domain.repository.GroupRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class GroupRepositoryModule {

    @Binds
    @Singleton
    abstract fun bindGroupRepository(
        implementation: GroupRepositoryImpl
    ): GroupRepository
}