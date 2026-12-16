package com.example.qevin.data.remote
/*
import android.util.Log
import com.example.qevin.data.remote.model.ConversationDocument
import com.example.qevin.data.remote.model.MessageDocument
import com.example.qevin.domain.model.ConversationIds
import com.example.qevin.domain.model.ConversationType
import com.example.qevin.domain.model.Message
import com.example.qevin.domain.model.MessageType
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FirestoreMessageDataSource @Inject constructor(
    private val firestore: FirebaseFirestore
) {

    private val conversationsCollection =
        firestore.collection(ConversationDocument.COLLECTION)

    suspend fun sendTextMessage(
        conversationId: String,
        senderUid: String,
        text: String,
        messageId: String? = null
    ): String {
        val body = text.trim()

        require(conversationId.isNotBlank()) { "Conversation ID cannot be empty." }
        require(senderUid.isNotBlank()) { "Sender ID cannot be empty." }
        require(body.isNotEmpty()) { "Message cannot be empty." }
        require(body.length <= MAX_TEXT_LENGTH) { "Message is too long." }

        require(messageId == null || (messageId.isNotBlank() && '/' !in messageId)) {
            "Message ID is not valid."
        }

        val conversationRef = conversationsCollection.document(conversationId)
        val messageRef = if (messageId == null) {
            conversationRef.collection(MESSAGES).document()
        } else {
            conversationRef.collection(MESSAGES).document(messageId)
        }
        firestore.runTransaction { transaction ->

            // All reads before writes.
            val snapshot = transaction.get(conversationRef)
            val isNewConversation = !snapshot.exists()


            // A retry of a message that already reached the server must neither
            // fail nor be written twice. A brand-new conversation cannot contain
            // it yet, and reading its messages would be denied by the rules.
            if (!isNewConversation && messageId != null &&
                transaction.get(messageRef).exists()
            ) {
                return@runTransaction Unit
            }

            val participants: List<String> = if (isNewConversation) {
                val recipient = ConversationIds.otherParticipant(conversationId, senderUid)
                    ?: throw IllegalStateException("Conversation does not exist.")
                listOf(senderUid, recipient).sorted()
            } else {
                @Suppress("UNCHECKED_CAST")
                val existing = snapshot.get(ConversationDocument.FIELD_PARTICIPANTS)
                        as? List<String> ?: emptyList()

                check(senderUid in existing) {
                    "You are not a participant in this conversation."
                }
                existing
            }

            transaction.set(
                messageRef,
                mapOf(
                    "messageId" to messageRef.id,
                    "senderId" to senderUid,
                    "text" to body,
                    "type" to MessageType.TEXT.value,
                    "sentAt" to FieldValue.serverTimestamp(),
                    "status" to STATUS_SENT
                )
            )

            // Sender's unread resets to 0, everyone else's increments.
            val unreadCounts = buildMap<String, Any> {
                participants.forEach { uid ->
                    put(uid, if (uid == senderUid) 0L else FieldValue.increment(1))
                }
            }

            val summary = mutableMapOf<String, Any>(
                "lastMessage" to mapOf(
                    "messageId" to messageRef.id,
                    "senderId" to senderUid,
                    // Keep the conversation document small.
                    "text" to body.take(PREVIEW_LENGTH),
                    "type" to MessageType.TEXT.value,
                    "sentAt" to FieldValue.serverTimestamp(),
                    "deleted" to false
                ),
                "unreadCounts" to unreadCounts,
                ConversationDocument.FIELD_UPDATED_AT to FieldValue.serverTimestamp()
            )

            if (isNewConversation) {
                summary["conversationId"] = conversationId
                summary["type"] = ConversationType.DIRECT.value
                summary[ConversationDocument.FIELD_PARTICIPANTS] = participants
                summary["createdAt"] = FieldValue.serverTimestamp()
            }

            // Merge keeps untouched fields and merges the nested unreadCounts map.
            transaction.set(conversationRef, summary, SetOptions.merge())

            Unit
        }.await()
        return messageRef.id
    }

    /**
     * Sets unreadCounts.<uid> to 0 and readAt.<uid> to the server time using
     * field-path updates, so other participants' entries are never touched.
     * A missing document is ignored.
     */
    suspend fun markConversationRead(
        conversationId: String,
        uid: String
    ) {
        require(conversationId.isNotBlank()) { "Conversation ID cannot be empty." }
        require(uid.isNotBlank()) { "User ID cannot be empty." }

        try {
            conversationsCollection
                .document(conversationId)
                .update(
                    FieldPath.of(FIELD_UNREAD_COUNTS, uid), 0L,
                    FieldPath.of(FIELD_READ_AT, uid), FieldValue.serverTimestamp()
                )
                .await()
        } catch (exception: FirebaseFirestoreException) {
            if (exception.code == FirebaseFirestoreException.Code.NOT_FOUND) return
            throw exception
        }
    }

    /**
     * The newest [limit] messages, returned oldest first. Your own pending
     * writes appear immediately (latency compensation) and are flagged until
     * the server confirms them.
     */
    fun observeMessages(
        conversationId: String,
        limit: Long = MESSAGE_LIMIT
    ): Flow<List<Message>> = callbackFlow {

        val listener = conversationsCollection
            .document(conversationId)
            .collection(MessageDocument.COLLECTION)
            .orderBy(MessageDocument.FIELD_SENT_AT, Query.Direction.DESCENDING)
            .limit(limit)
            // INCLUDE so we are also notified when a pending write is confirmed.
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->

                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }

                if (snapshot == null) return@addSnapshotListener

                // Newest-first from the query, so reverse for display.
                trySend(snapshot.documents.mapNotNull(::parseMessage).reversed())
            }

        awaitClose { listener.remove() }
    }

    // Skips malformed documents instead of failing the whole list.
    private fun parseMessage(document: DocumentSnapshot): Message? {
        return try {
            document
                .toObject(
                    MessageDocument::class.java,
                    ServerTimestampBehavior.ESTIMATE
                )
                ?.toDomainOrNull(
                    documentId = document.id,
                    isPending = document.metadata.hasPendingWrites()
                )
        } catch (exception: RuntimeException) {
            Log.w(TAG, "Skipping invalid message ${document.id}", exception)
            null
        }
    }

    /**
     * One page of messages older than [beforeMessageId], oldest first.
     * The cursor is the real document, so messages with the same timestamp
     * are never skipped.
     */
    suspend fun loadOlderMessages(
        conversationId: String,
        beforeMessageId: String,
        pageSize: Int
    ): List<Message> {
        require(conversationId.isNotBlank()) { "Conversation ID cannot be empty." }
        require(beforeMessageId.isNotBlank()) { "Message ID cannot be empty." }
        require(pageSize > 0) { "Page size must be positive." }

        val messagesRef = conversationsCollection
            .document(conversationId)
            .collection(MESSAGES)

        val cursor = messagesRef.document(beforeMessageId).get().await()
        check(cursor.exists()) { "Message not found." }

        return messagesRef
            .orderBy(MessageDocument.FIELD_SENT_AT, Query.Direction.DESCENDING)
            .startAfter(cursor)
            .limit(pageSize.toLong())
            .get()
            .await()
            .documents
            .mapNotNull(::parseMessage)
            .reversed() // newest-first from the query, so reverse for display
    }

    /**
     * Soft-deletes your own message. One transaction: the message is cleared
     * and, when it is the conversation's last message, the summary is marked
     * deleted in the same commit (the security rules require both together).
     * Deleting twice is a no-op. Needs a connection.
     */
    suspend fun deleteMessage(
        conversationId: String,
        messageId: String,
        uid: String
    ) {
        require(conversationId.isNotBlank()) { "Conversation ID cannot be empty." }
        require(messageId.isNotBlank() && '/' !in messageId) { "Message ID is not valid." }
        require(uid.isNotBlank()) { "User ID cannot be empty." }

        val conversationRef = conversationsCollection.document(conversationId)
        val messageRef = conversationRef.collection(MESSAGES).document(messageId)

        firestore.runTransaction { transaction ->
            // All reads before writes.
            val conversation = transaction.get(conversationRef)
            val message = transaction.get(messageRef)

            check(conversation.exists()) { "Conversation does not exist." }
            check(message.exists()) { "Message not found." }
            check(message.getString("senderId") == uid) {
                "You can only delete your own messages."
            }

            if (message.getBoolean("deleted") == true) {
                return@runTransaction Unit
            }

            transaction.update(
                messageRef,
                mapOf(
                    "deleted" to true,
                    "deletedAt" to FieldValue.serverTimestamp(),
                    "text" to ""
                )
            )

            if (conversation.getString("lastMessage.messageId") == messageId) {
                transaction.update(
                    conversationRef,
                    FieldPath.of("lastMessage", "deleted"), true,
                    FieldPath.of("lastMessage", "text"), ""
                )
            }

            Unit
        }.await()
    }

    private companion object {
        const val TAG = "QEVIN_MESSAGES"
        const val MESSAGES = "messages"
        const val STATUS_SENT = "sent"
        const val FIELD_UNREAD_COUNTS = "unreadCounts"
        const val FIELD_READ_AT = "readAt"
        const val MAX_TEXT_LENGTH = 4000
        const val PREVIEW_LENGTH = 200
        const val MESSAGE_LIMIT = 100L
    }
}

 */

import android.util.Log
import com.example.qevin.data.remote.model.ConversationDocument
import com.example.qevin.data.remote.model.MessageDocument
import com.example.qevin.data.remote.model.StoredMessage
import com.example.qevin.domain.crypto.UnsupportedConversationException
import com.example.qevin.domain.model.ConversationIds
import com.example.qevin.domain.model.ConversationType
import com.example.qevin.domain.model.EncryptedPayload
import com.example.qevin.domain.model.MessageType
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FirestoreMessageDataSource @Inject constructor(
    private val firestore: FirebaseFirestore
) {

    private val conversationsCollection =
        firestore.collection(ConversationDocument.COLLECTION)

    /**
     * Writes an already-encrypted message and updates the conversation
     * summary in one transaction. The summary never carries message text.
     * Safe to repeat for the same [messageId]: an existing message is left
     * untouched. Creates the direct conversation if it does not exist.
     */
    suspend fun sendEncryptedMessage(
        conversationId: String,
        senderUid: String,
        payload: EncryptedPayload,
        messageId: String
    ): String {
        require(conversationId.isNotBlank()) { "Conversation ID cannot be empty." }
        require(senderUid.isNotBlank()) { "Sender ID cannot be empty." }
        require(messageId.isNotBlank() && '/' !in messageId) { "Message ID is not valid." }

        val conversationRef = conversationsCollection.document(conversationId)
        val messageRef = conversationRef.collection(MESSAGES).document(messageId)

        firestore.runTransaction { transaction ->

            // All reads before writes.
            val snapshot = transaction.get(conversationRef)
            val isNewConversation = !snapshot.exists()

            // A retry of a message that already reached the server must neither
            // fail nor be written twice. A brand-new conversation cannot contain
            // it yet, and reading its messages would be denied by the rules.
            if (!isNewConversation && transaction.get(messageRef).exists()) {
                return@runTransaction Unit
            }

            val participants: List<String> = if (isNewConversation) {
                val recipient = ConversationIds.otherParticipant(conversationId, senderUid)
                    ?: throw IllegalStateException("Conversation does not exist.")
                listOf(senderUid, recipient).sorted()
            } else {
                if (snapshot.getString("type") != ConversationType.DIRECT.value) {
                    throw UnsupportedConversationException()
                }
                @Suppress("UNCHECKED_CAST")
                val existing = snapshot.get(ConversationDocument.FIELD_PARTICIPANTS)
                        as? List<String> ?: emptyList()

                check(senderUid in existing) {
                    "You are not a participant in this conversation."
                }
                existing
            }

            // Every member must be able to open the message.
            check(payload.wraps.keys == participants.toSet()) {
                "Message keys do not match the conversation members."
            }

            transaction.set(
                messageRef,
                mapOf(
                    "messageId" to messageRef.id,
                    "senderId" to senderUid,
                    "type" to MessageType.TEXT.value,
                    "sentAt" to FieldValue.serverTimestamp(),
                    "status" to STATUS_SENT,
                    "enc" to mapOf(
                        "v" to payload.version.toLong(),
                        "alg" to payload.algorithm,
                        "ct" to payload.ciphertext,
                        "wraps" to payload.wraps
                    )
                )
            )

            // Sender's unread resets to 0, everyone else's increments.
            val unreadCounts = buildMap<String, Any> {
                participants.forEach { uid ->
                    put(uid, if (uid == senderUid) 0L else FieldValue.increment(1))
                }
            }

            val summary = mutableMapOf<String, Any>(
                "lastMessage" to mapOf(
                    "messageId" to messageRef.id,
                    "senderId" to senderUid,
                    // Never any message content in the summary.
                    "text" to "",
                    "type" to MessageType.TEXT.value,
                    "sentAt" to FieldValue.serverTimestamp(),
                    "deleted" to false
                ),
                "unreadCounts" to unreadCounts,
                ConversationDocument.FIELD_UPDATED_AT to FieldValue.serverTimestamp()
            )

            if (isNewConversation) {
                summary["conversationId"] = conversationId
                summary["type"] = ConversationType.DIRECT.value
                summary[ConversationDocument.FIELD_PARTICIPANTS] = participants
                summary["createdAt"] = FieldValue.serverTimestamp()
            }

            // Merge keeps untouched fields and merges the nested unreadCounts map.
            transaction.set(conversationRef, summary, SetOptions.merge())

            Unit
        }.await()
        return messageRef.id
    }

    /**
     * Sets unreadCounts.<uid> to 0 and readAt.<uid> to the server time using
     * field-path updates, so other participants' entries are never touched.
     * A missing document is ignored.
     */
    suspend fun markConversationRead(
        conversationId: String,
        uid: String
    ) {
        require(conversationId.isNotBlank()) { "Conversation ID cannot be empty." }
        require(uid.isNotBlank()) { "User ID cannot be empty." }

        try {
            conversationsCollection
                .document(conversationId)
                .update(
                    FieldPath.of(FIELD_UNREAD_COUNTS, uid), 0L,
                    FieldPath.of(FIELD_READ_AT, uid), FieldValue.serverTimestamp()
                )
                .await()
        } catch (exception: FirebaseFirestoreException) {
            if (exception.code == FirebaseFirestoreException.Code.NOT_FOUND) return
            throw exception
        }
    }

    /**
     * The newest [limit] messages, returned oldest first, still encrypted.
     * Your own pending writes appear immediately (latency compensation) and
     * are flagged until the server confirms them.
     */
    fun observeMessages(
        conversationId: String,
        limit: Long = MESSAGE_LIMIT
    ): Flow<List<StoredMessage>> = callbackFlow {

        val listener = conversationsCollection
            .document(conversationId)
            .collection(MessageDocument.COLLECTION)
            .orderBy(MessageDocument.FIELD_SENT_AT, Query.Direction.DESCENDING)
            .limit(limit)
            // INCLUDE so we are also notified when a pending write is confirmed.
            .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->

                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }

                if (snapshot == null) return@addSnapshotListener

                // Newest-first from the query, so reverse for display.
                trySend(snapshot.documents.mapNotNull(::parseMessage).reversed())
            }

        awaitClose { listener.remove() }
    }

    // Skips malformed documents instead of failing the whole list.
    private fun parseMessage(document: DocumentSnapshot): StoredMessage? {
        return try {
            document
                .toObject(
                    MessageDocument::class.java,
                    ServerTimestampBehavior.ESTIMATE
                )
                ?.toStoredOrNull(
                    documentId = document.id,
                    isPending = document.metadata.hasPendingWrites()
                )
        } catch (exception: RuntimeException) {
            Log.w(TAG, "Skipping invalid message ${document.id}", exception)
            null
        }
    }

    /**
     * One page of messages older than [beforeMessageId], oldest first, still
     * encrypted. The cursor is the real document, so messages with the same
     * timestamp are never skipped.
     */
    suspend fun loadOlderMessages(
        conversationId: String,
        beforeMessageId: String,
        pageSize: Int
    ): List<StoredMessage> {
        require(conversationId.isNotBlank()) { "Conversation ID cannot be empty." }
        require(beforeMessageId.isNotBlank()) { "Message ID cannot be empty." }
        require(pageSize > 0) { "Page size must be positive." }

        val messagesRef = conversationsCollection
            .document(conversationId)
            .collection(MESSAGES)

        val cursor = messagesRef.document(beforeMessageId).get().await()
        check(cursor.exists()) { "Message not found." }

        return messagesRef
            .orderBy(MessageDocument.FIELD_SENT_AT, Query.Direction.DESCENDING)
            .startAfter(cursor)
            .limit(pageSize.toLong())
            .get()
            .await()
            .documents
            .mapNotNull(::parseMessage)
            .reversed() // newest-first from the query, so reverse for display
    }

    /**
     * Soft-deletes your own message: the encrypted payload is removed. One
     * transaction: when it is the conversation's last message, the summary
     * is marked deleted in the same commit (the rules require both together).
     * Deleting twice is a no-op. Needs a connection.
     */
    suspend fun deleteMessage(
        conversationId: String,
        messageId: String,
        uid: String
    ) {
        require(conversationId.isNotBlank()) { "Conversation ID cannot be empty." }
        require(messageId.isNotBlank() && '/' !in messageId) { "Message ID is not valid." }
        require(uid.isNotBlank()) { "User ID cannot be empty." }

        val conversationRef = conversationsCollection.document(conversationId)
        val messageRef = conversationRef.collection(MESSAGES).document(messageId)

        firestore.runTransaction { transaction ->
            // All reads before writes.
            val conversation = transaction.get(conversationRef)
            val message = transaction.get(messageRef)

            check(conversation.exists()) { "Conversation does not exist." }
            check(message.exists()) { "Message not found." }
            check(message.getString("senderId") == uid) {
                "You can only delete your own messages."
            }

            if (message.getBoolean("deleted") == true) {
                return@runTransaction Unit
            }

            transaction.update(
                messageRef,
                mapOf(
                    "deleted" to true,
                    "deletedAt" to FieldValue.serverTimestamp(),
                    "enc" to FieldValue.delete()
                )
            )

            if (conversation.getString("lastMessage.messageId") == messageId) {
                transaction.update(
                    conversationRef,
                    FieldPath.of("lastMessage", "deleted"), true,
                    FieldPath.of("lastMessage", "text"), ""
                )
            }

            Unit
        }.await()
    }

    private companion object {
        const val TAG = "QEVIN_MESSAGES"
        const val MESSAGES = "messages"
        const val STATUS_SENT = "sent"
        const val FIELD_UNREAD_COUNTS = "unreadCounts"
        const val FIELD_READ_AT = "readAt"
        const val MESSAGE_LIMIT = 100L
    }
}