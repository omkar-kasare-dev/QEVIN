package com.example.qevin.domain.repository

import kotlinx.coroutines.flow.Flow

enum class CallPhase { NONE, INCOMING, OUTGOING, ACTIVE }

/** Sounds, notifications and background running for a call. */
interface CallAlerts {
    val hangUpRequests: Flow<Unit>
    val declineRequests: Flow<Unit>
    fun show(phase: CallPhase, name: String, video: Boolean = false)
}