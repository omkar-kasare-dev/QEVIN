package com.example.qevin.data.repository

import com.example.qevin.data.remote.FirestoreMessageDataSource
import com.example.qevin.data.remote.model.StoredMessage
import com.example.qevin.domain.crypto.DecryptFailure
import com.example.qevin.domain.crypto.DecryptResult
import com.example.qevin.domain.crypto.MembersWithoutKeysException
import com.example.qevin.domain.crypto.MessageCipher
import com.example.qevin.domain.crypto.MessageContext
import com.example.qevin.domain.crypto.RecipientKey
import com.example.qevin.domain.crypto.RecipientKeyInvalidException
import com.example.qevin.domain.crypto.RecipientKeyMissingException
import com.example.qevin.domain.model.ConversationIds
import com.example.qevin.domain.model.Message
import com.example.qevin.domain.model.MessageSearchHit
import com.example.qevin.domain.model.MessageType
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.MessageRepository
import com.example.qevin.domain.repository.PrivacySettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MessageRepositoryImpl @Inject constructor(
    private val dataSource: FirestoreMessageDataSource,
    private val keyDirectory: PublicKeyDirectory,
    private val cipher: MessageCipher,
    private val authRepository: AuthRepository,
    private val privacySettings: PrivacySettingsRepository
) : MessageRepository {

    private class CachedText(
        val conversationId: String,
        val messageId: String,
        val senderId: String,
        val text: String,
        @Volatile var sentAt: Long?
    )

    // Decrypted text, so a message is opened once, not on every snapshot.
    // In memory only, bounded, keyed by user so accounts never share entries.
    private val plaintextCache = object : LinkedHashMap<String, CachedText>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedText>?): Boolean =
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

        val id = messageId ?: UUID.randomUUID().toString()

        // Direct IDs name both people. Anything else must be an existing group,
        // whose current members are read from the server.
        val directRecipient = ConversationIds.otherParticipant(conversationId, senderUid)
        val others: List<String>
        val maxKeyAgeMs: Long
        if (directRecipient != null) {
            others = listOf(directRecipient)
            maxKeyAgeMs = 0L // always the current key
        } else {
            val participants = dataSource.fetchGroupParticipants(conversationId)
            check(senderUid in participants) {
                "You are not a participant in this conversation."
            }
            others = participants.filter { it != senderUid }
            maxKeyAgeMs = GROUP_KEY_MAX_AGE_MS
        }

        val lookups = keyDirectory.lookup(others, maxKeyAgeMs)
        val recipients = LinkedHashMap<String, RecipientKey>()
        val missing = ArrayList<String>()
        for (uid in others) {
            when (val lookup = lookups[uid]) {
                is KeyLookup.Found -> recipients[uid] = RecipientKey(uid, lookup.bytes)
                KeyLookup.Invalid -> throw RecipientKeyInvalidException()
                else -> missing += uid
            }
        }
        if (missing.isNotEmpty()) {
            throw if (directRecipient != null) {
                RecipientKeyMissingException()
            } else {
                MembersWithoutKeysException(missing)
            }
        }

        val payload = cipher.encrypt(
            context = MessageContext(conversationId, id, senderUid),
            plaintext = body,
            recipients = recipients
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
            uid = uid,
            sendReceipt = privacySettings.readReceiptsEnabled(uid)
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

    /** Turns a stored message into a readable one, or flags why it is not. */
    private suspend fun open(conversationId: String, uid: String, stored: StoredMessage): Message {
        val message = stored.message
        if (message.type != MessageType.TEXT) return message

        val cacheKey = "$uid|$conversationId|${message.id}"

        if (message.isDeleted) {
            // A deleted message must not stay searchable.
            synchronized(plaintextCache) { plaintextCache.remove(cacheKey) }
            return message
        }

        val payload = stored.payload ?: return message.copy(decryptFailed = true)

        val cached = synchronized(plaintextCache) {
            plaintextCache[cacheKey]?.also { entry ->
                message.sentAt?.let { entry.sentAt = it }
            }
        }
        if (cached != null) return message.copy(text = cached.text)

        val result = cipher.decrypt(
            context = MessageContext(conversationId, message.id, message.senderId),
            myUid = uid,
            payload = payload
        )

        return when (result) {
            is DecryptResult.Success -> {
                synchronized(plaintextCache) {
                    plaintextCache[cacheKey] = CachedText(
                        conversationId = conversationId,
                        messageId = message.id,
                        senderId = message.senderId,
                        text = result.text,
                        sentAt = message.sentAt
                    )
                }
                message.copy(text = result.text)
            }
            is DecryptResult.Failure -> message.copy(
                decryptFailed = true,
                // No wrap for this user: sent before they joined the group.
                sentBeforeJoining = result.reason == DecryptFailure.NO_KEY_FOR_THIS_USER
            )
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

    // Drafts contract implementation
    private val drafts = ConcurrentHashMap<String, String>()

    override fun draft(conversationId: String): String = drafts[conversationId].orEmpty()

    override fun saveDraft(conversationId: String, text: String) {
        if (text.isBlank()) drafts.remove(conversationId) else drafts[conversationId] = text
    }

    override fun clearLocalCaches() {
        synchronized(plaintextCache) { plaintextCache.clear() }
        keyDirectory.clear()
        drafts.clear()
    }

    override fun searchLoadedMessages(
        uid: String,
        term: String,
        limit: Int
    ): List<MessageSearchHit> {
        val needle = term.trim()
        if (needle.length < 2 || limit <= 0) return emptyList()

        val prefix = "$uid|"
        val entries = synchronized(plaintextCache) {
            plaintextCache.entries
                .filter { it.key.startsWith(prefix) }
                .map { it.value }
        }

        return entries
            .filter { it.text.contains(needle, ignoreCase = true) }
            // Messages with no time yet are your own just-sent ones: newest.
            .sortedByDescending { it.sentAt ?: Long.MAX_VALUE }
            .take(limit)
            .map {
                MessageSearchHit(it.conversationId, it.messageId, it.senderId, it.text, it.sentAt)
            }
    }



    private companion object {
        const val MAX_TEXT_LENGTH = 4000
        const val CACHE_SIZE = 1000

        // Cached group member keys may be this old. A member who reset their
        // key within this window cannot read messages sent in it.
        const val GROUP_KEY_MAX_AGE_MS = 120_000L
    }
}