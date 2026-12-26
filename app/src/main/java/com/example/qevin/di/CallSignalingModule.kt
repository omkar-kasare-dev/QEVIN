package com.example.qevin.di

import com.example.qevin.data.repository.CallSignalingRepositoryImpl
import com.example.qevin.domain.repository.CallSignalingRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import com.example.qevin.data.call.WebRtcVoiceEngine
import com.example.qevin.domain.repository.VoiceEngine

@Module
@InstallIn(SingletonComponent::class)
abstract class CallSignalingModule {
    @Binds
    abstract fun bindCallSignaling(impl: CallSignalingRepositoryImpl): CallSignalingRepository

    @Binds
    abstract fun bindVoiceEngine(impl: WebRtcVoiceEngine): VoiceEngine
}