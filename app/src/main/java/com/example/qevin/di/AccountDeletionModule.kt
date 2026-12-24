package com.example.qevin.di

import com.example.qevin.data.repository.AccountDeletionRepositoryImpl
import com.example.qevin.domain.repository.AccountDeletionRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AccountDeletionModule {
    @Binds
    @Singleton
    abstract fun bindAccountDeletionRepository(
        implementation: AccountDeletionRepositoryImpl
    ): AccountDeletionRepository
}