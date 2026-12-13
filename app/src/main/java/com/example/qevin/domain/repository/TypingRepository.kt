package com.example.qevin.domain.repository

import kotlinx.coroutines.flow.Flow

interface TypingRepository {

    /**
     * Marks you as typing (or not) in a conversation. Fire-and-forget: it
     * never throws and never waits for the network.
     */
    fun setTyping(conversationId: String, uid: String, typing: Boolean)

    /**
     * UIDs of other people currently typing in the conversation. Emits an
     * empty set immediately. Entries that stop refreshing expire on their own.
     */
    fun observeTyping(conversationId: String, myUid: String): Flow<Set<String>>
}