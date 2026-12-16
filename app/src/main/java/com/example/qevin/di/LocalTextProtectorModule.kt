package com.example.qevin.di

import com.example.qevin.data.crypto.TinkLocalTextProtector
import com.example.qevin.domain.crypto.LocalTextProtector
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class LocalTextProtectorModule {

    @Binds
    @Singleton
    abstract fun bindLocalTextProtector(impl: TinkLocalTextProtector): LocalTextProtector
}