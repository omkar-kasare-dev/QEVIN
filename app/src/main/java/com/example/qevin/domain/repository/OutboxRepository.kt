package com.example.qevin.domain.repository

import com.example.qevin.domain.model.OutboxMessage
import kotlinx.coroutines.flow.Flow

interface OutboxRepository {

    /** Starts background sending while the app is alive. Repeated calls are ignored. */
    fun start()

    /** Your unsent and recently sent messages in one conversation, oldest first. */
    fun observe(conversationId: String, uid: String): Flow<List<OutboxMessage>>

    /** Saves the message locally and asks for it to be sent. Returns its local ID. */
    suspend fun enqueue(conversationId: String, senderUid: String, text: String): String

    /** Queues a failed message again. */
    suspend fun retry(localId: String)

    /** Removes a failed message. */
    suspend fun discard(localId: String)
}