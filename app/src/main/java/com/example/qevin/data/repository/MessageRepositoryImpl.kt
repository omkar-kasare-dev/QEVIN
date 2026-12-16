package com.example.qevin.data.repository
/*
import com.example.qevin.data.remote.FirestoreMessageDataSource
import com.example.qevin.domain.model.Message
import com.example.qevin.domain.repository.MessageRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MessageRepositoryImpl @Inject constructor(
    private val dataSource: FirestoreMessageDataSource
) : MessageRepository {

    override suspend fun sendTextMessage(
        conversationId: String,
        senderUid: String,
        text: String,
        messageId: String?
    ): Result<String> = safeResult {
        dataSource.sendTextMessage(
            conversationId = conversationId,
            senderUid = senderUid,
            text = text,
            messageId = messageId
        )
    }

    override suspend fun markConversationRead(
        conversationId: String,
        uid: String
    ): Result<Unit> = safeResult {
        dataSource.markConversationRead(
            conversationId = conversationId,
            uid = uid
        )
    }

    override fun observeMessages(conversationId: String): Flow<List<Message>> =
        dataSource
            .observeMessages(conversationId)
            .distinctUntilChanged()


    override suspend fun loadOlderMessages(
        conversationId: String,
        beforeMessageId: String,
        pageSize: Int
    ): Result<List<Message>> = safeResult {
        dataSource.loadOlderMessages(
            conversationId = conversationId,
            beforeMessageId = beforeMessageId,
            pageSize = pageSize
        )
    }

    override suspend fun deleteMessage(
        conversationId: String,
        messageId: String,
        uid: String
    ): Result<Unit> = safeResult {
        dataSource.deleteMessage(
            conversationId = conversationId,
            messageId = messageId,
            uid = uid
        )
    }

    private suspend fun <T> safeResult(block: suspend () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Result.failure(exception)
        }
    }
}

 */

import com.example.qevin.data.remote.FirestoreMessageDataSource
import com.example.qevin.data.remote.FirestorePublicKeyDataSource
import com.example.qevin.data.remote.model.StoredMessage
import com.example.qevin.domain.crypto.DecryptResult
import com.example.qevin.domain.crypto.MessageCipher
import com.example.qevin.domain.crypto.MessageContext
import com.example.qevin.domain.crypto.RecipientKey
import com.example.qevin.domain.crypto.RecipientKeyInvalidException
import com.example.qevin.domain.crypto.RecipientKeyMissingException
import com.example.qevin.domain.crypto.UnsupportedConversationException
import com.example.qevin.domain.model.ConversationIds
import com.example.qevin.domain.model.Message
import com.example.qevin.domain.model.MessageType
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.MessageRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.util.Base64
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MessageRepositoryImpl @Inject constructor(
    private val dataSource: FirestoreMessageDataSource,
    private val publicKeys: FirestorePublicKeyDataSource,
    private val cipher: MessageCipher,
    private val authRepository: AuthRepository
) : MessageRepository {

    // Decrypted text, so a message is opened once, not on every snapshot.
    // In memory only, bounded, keyed by user so accounts never share entries.
    private val plaintextCache = object : LinkedHashMap<String, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > CACHE_SIZE
    }

    override suspend fun sendTextMessage(
        conversationId: String,
        senderUid: String,
        text: String,
        messageId: String?
    ): Result<String> = safeResult {
        val body = text.trim()

        require(conversationId.isNotBlank()) { "Conversation ID cannot be empty." }
        require(senderUid.isNotBlank()) { "Sender ID cannot be empty." }
        require(body.isNotEmpty()) { "Message cannot be empty." }
        require(body.length <= MAX_TEXT_LENGTH) { "Message is too long." }
        require(
            messageId == null ||
                    (messageId.isNotBlank() && '/' !in messageId && '|' !in messageId)
        ) { "Message ID is not valid." }

        // Direct IDs name both people, so no read is needed to find the recipient.
        val recipientUid = ConversationIds.otherParticipant(conversationId, senderUid)
            ?: throw UnsupportedConversationException()

        val id = messageId ?: UUID.randomUUID().toString()

        // Always the current key, read from the server.
        val published = publicKeys.fetch(recipientUid)
            ?: throw RecipientKeyMissingException()
        val recipientBytes = try {
            Base64.getDecoder().decode(published.publicKeyset)
        } catch (exception: IllegalArgumentException) {
            throw RecipientKeyInvalidException()
        }
        if (recipientBytes.isEmpty()) throw RecipientKeyInvalidException()

        val payload = cipher.encrypt(
            context = MessageContext(conversationId, id, senderUid),
            plaintext = body,
            recipients = mapOf(recipientUid to RecipientKey(recipientUid, recipientBytes))
        )

        dataSource.sendEncryptedMessage(
            conversationId = conversationId,
            senderUid = senderUid,
            payload = payload,
            messageId = id
        )
    }

    override suspend fun markConversationRead(
        conversationId: String,
        uid: String
    ): Result<Unit> = safeResult {
        dataSource.markConversationRead(
            conversationId = conversationId,
            uid = uid
        )
    }

    override fun observeMessages(conversationId: String): Flow<List<Message>> =
        flow {
            val uid = authRepository.currentUser.first()?.id
            if (uid == null) {
                emit(emptyList())
            } else {
                emitAll(
                    dataSource.observeMessages(conversationId)
                        .map { list -> list.map { open(conversationId, uid, it) } }
                )
            }
        }
            .distinctUntilChanged()
            .flowOn(Dispatchers.Default)

    override suspend fun loadOlderMessages(
        conversationId: String,
        beforeMessageId: String,
        pageSize: Int
    ): Result<List<Message>> = safeResult {
        val uid = authRepository.currentUser.first()?.id
            ?: throw IllegalStateException("You are signed out.")

        dataSource.loadOlderMessages(
            conversationId = conversationId,
            beforeMessageId = beforeMessageId,
            pageSize = pageSize
        ).map { open(conversationId, uid, it) }
    }

    override suspend fun deleteMessage(
        conversationId: String,
        messageId: String,
        uid: String
    ): Result<Unit> = safeResult {
        dataSource.deleteMessage(
            conversationId = conversationId,
            messageId = messageId,
            uid = uid
        )
    }

    /** Turns a stored message into a readable one, or flags it as undecryptable. */
    private suspend fun open(conversationId: String, uid: String, stored: StoredMessage): Message {
        val message = stored.message
        if (message.type != MessageType.TEXT || message.isDeleted) return message

        val payload = stored.payload ?: return message.copy(decryptFailed = true)

        val cacheKey = "$uid|$conversationId|${message.id}"
        synchronized(plaintextCache) { plaintextCache[cacheKey] }
            ?.let { return message.copy(text = it) }

        val result = cipher.decrypt(
            context = MessageContext(conversationId, message.id, message.senderId),
            myUid = uid,
            payload = payload
        )

        return when (result) {
            is DecryptResult.Success -> {
                synchronized(plaintextCache) { plaintextCache[cacheKey] = result.text }
                message.copy(text = result.text)
            }
            is DecryptResult.Failure -> message.copy(decryptFailed = true)
        }
    }

    private suspend fun <T> safeResult(block: suspend () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Result.failure(exception)
        }
    }

    private companion object {
        const val MAX_TEXT_LENGTH = 4000
        const val CACHE_SIZE = 1000
    }
}