package com.example.qevin.domain.repository

import kotlinx.coroutines.flow.Flow

data class CallSession(
    val id: String,
    val callerId: String,
    val calleeId: String,
    val status: String, // ringing, accepted, declined, ended
    val createdAt: Long,
    val offer: String?,
    val answer: String?,
    val video: Boolean
)

data class IceData(val candidate: String, val sdpMid: String, val sdpMLineIndex: Int)

data class CallRestart(val attempt: Int, val offer: String, val answer: String?)

/** The call was answered or finished before this phone could accept it. */
class CallNotRingingException : Exception()

interface CallSignalingRepository {
    suspend fun start(callerId: String, calleeId: String, offer: String, video: Boolean): String
    suspend fun accept(callId: String, answer: String)
    suspend fun setStatus(callId: String, status: String)
    fun observe(callId: String): Flow<CallSession?>
    fun observeIncoming(uid: String): Flow<CallSession?>
    suspend fun addCandidate(callId: String, senderId: String, ice: IceData)
    fun observeCandidates(callId: String, myUid: String): Flow<IceData>
    /** The current server time in milliseconds, as best this phone knows it. */
    fun serverNow(): Long

    /** Ends a call even if the screen that started it is gone. Best effort. */
    fun finishInBackground(callId: String)

    suspend fun offerRestart(callId: String, offer: String): Int
    suspend fun answerRestart(callId: String, attempt: Int, answer: String)
    fun observeRestart(callId: String): Flow<CallRestart?>

}