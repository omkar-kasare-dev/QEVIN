package com.example.qevin.di

import com.example.qevin.data.repository.ContactSyncRepositoryImpl
import com.example.qevin.domain.repository.ContactSyncRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ContactSyncRepositoryModule {

    @Binds
    @Singleton
    abstract fun bindContactSyncRepository(
        implementation: ContactSyncRepositoryImpl
    ): ContactSyncRepository
}