package com.example.qevin.domain.repository

import kotlinx.coroutines.flow.Flow

data class CallSession(
    val id: String,
    val callerId: String,
    val calleeId: String,
    val status: String, // ringing, accepted, declined, ended
    val createdAt: Long
)

interface CallSignalingRepository {
    suspend fun start(callerId: String, calleeId: String): String
    suspend fun setStatus(callId: String, status: String)
    fun observe(callId: String): Flow<CallSession?>
    fun observeIncoming(uid: String): Flow<CallSession?>
}