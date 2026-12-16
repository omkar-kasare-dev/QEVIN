package com.example.qevin.di

import com.example.qevin.data.crypto.TinkMessageCipher
import com.example.qevin.domain.crypto.MessageCipher
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class MessageCipherModule {

    @Binds
    @Singleton
    abstract fun bindMessageCipher(impl: TinkMessageCipher): MessageCipher
}