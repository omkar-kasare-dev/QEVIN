package com.example.qevin.domain.repository

import kotlinx.coroutines.flow.Flow

interface HiddenMessageRepository {

    /** IDs of messages this user removed from their own view in one conversation. */
    fun observeHidden(uid: String, conversationId: String): Flow<Set<String>>

    /** Hides a message on this device only. Safe to call twice. */
    suspend fun hide(uid: String, conversationId: String, messageId: String): Result<Unit>
}