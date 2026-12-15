package com.example.qevin.di


import com.example.qevin.data.repository.EncryptionKeyRepositoryImpl
import com.example.qevin.domain.repository.EncryptionKeyRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class EncryptionKeyModule {

    @Binds
    @Singleton
    abstract fun bindEncryptionKeyRepository(
        impl: EncryptionKeyRepositoryImpl
    ): EncryptionKeyRepository
}