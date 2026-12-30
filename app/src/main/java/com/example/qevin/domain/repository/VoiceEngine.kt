package com.example.qevin.domain.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

enum class MediaState { IDLE, CONNECTING, CONNECTED, RECONNECTING, FAILED }

interface VoiceEngine {
    val state: StateFlow<MediaState>
    val speakerOn: StateFlow<Boolean>
    fun start(video: Boolean)
    fun setCameraEnabled(enabled: Boolean)
    fun setVideoVisible(visible: Boolean)
    fun switchCamera()
    suspend fun createOffer(): String
    /** A new offer that moves a live call to the current network. */
    suspend fun createRestartOffer(): String
    suspend fun createAnswer(offer: String): String
    suspend fun acceptAnswer(answer: String)
    fun localCandidates(): Flow<IceData>
    fun addRemoteCandidate(ice: IceData)
    fun setMuted(muted: Boolean)
    fun setSpeaker(on: Boolean)

    fun close()
}