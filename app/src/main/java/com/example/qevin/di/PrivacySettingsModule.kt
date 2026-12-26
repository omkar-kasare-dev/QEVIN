package com.example.qevin.di

import com.example.qevin.data.repository.PrivacySettingsRepositoryImpl
import com.example.qevin.domain.repository.PrivacySettingsRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class PrivacySettingsModule {

    @Binds
    @Singleton
    abstract fun bindPrivacySettings(
        impl: PrivacySettingsRepositoryImpl
    ): PrivacySettingsRepository
}