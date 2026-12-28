package com.example.qevin.domain.repository

import com.example.qevin.domain.model.Message
import com.example.qevin.domain.model.MessageSearchHit
import kotlinx.coroutines.flow.Flow

object MessagePaging {
    /** Newest messages kept live. */
    const val LIVE_WINDOW = 50

    /** Messages fetched per "load older" request. */
    const val PAGE_SIZE = 50
}

interface MessageRepository {

    /**
     * Sends a text message and updates the conversation summary
     * (lastMessage, updatedAt, unreadCounts). Creates the direct
     * conversation if [conversationId] is a valid direct ID that
     * doesn't exist yet. Returns the message's ID.
     *
     * With a [messageId], sending the same message again is safe: if it
     * already reached the server, nothing is written a second time.
     */
    suspend fun sendTextMessage(
        conversationId: String,
        senderUid: String,
        text: String,
        messageId: String? = null
    ): Result<String>

    /**
     * Sets the given user's unread count on the conversation to zero.
     * Works for direct and group conversations. Only call it for a
     * conversation known to exist.
     */
    suspend fun markConversationRead(
        conversationId: String,
        uid: String
    ): Result<Unit>

    /**
     * Observes the most recent messages, oldest first. Only call it for a
     * conversation known to exist: the security rules deny reads otherwise.
     * The flow throws on Firestore errors; collectors should use .catch.
     * The listener is removed when collection stops.
     */
    fun observeMessages(conversationId: String): Flow<List<Message>>

    /**
     * One page of messages older than [beforeMessageId], returned oldest
     * first. A result shorter than [pageSize] means the start of the
     * conversation was reached. Fails when offline and not cached.
     */
    suspend fun loadOlderMessages(
        conversationId: String,
        beforeMessageId: String,
        pageSize: Int
    ): Result<List<Message>>


    /**
     * Deletes your own message for everyone (the document stays, its text is
     * cleared). Needs a connection. If it was the conversation's last
     * message, the conversation summary is updated in the same commit.
     */
    suspend fun deleteMessage(
        conversationId: String,
        messageId: String,
        uid: String
    ): Result<Unit>

    /**
     * Forgets decrypted text and other per-user data kept in memory. Call when
     * the signed-in user changes or signs out.
     */
    fun clearLocalCaches()

    /**
     * Searches messages this device has already decrypted in memory (not the
     * server). Newest first. Finds nothing for chats not opened yet.
     */
    fun searchLoadedMessages(uid: String, term: String, limit: Int): List<MessageSearchHit>

    /** Unsent text for one chat. Memory only. */
    fun draft(conversationId: String): String
    fun saveDraft(conversationId: String, text: String)
}