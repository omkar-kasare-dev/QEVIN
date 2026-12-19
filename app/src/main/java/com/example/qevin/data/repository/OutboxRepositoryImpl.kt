package com.example.qevin.data.repository

import com.example.qevin.data.outbox.OutboxBinding
import com.example.qevin.data.outbox.OutboxDao
import com.example.qevin.data.outbox.OutboxMessageEntity
import com.example.qevin.data.outbox.OutboxProcessor
import com.example.qevin.data.outbox.OutboxScheduler
import com.example.qevin.data.outbox.OutboxState
import com.example.qevin.domain.crypto.LocalTextProtector
import com.example.qevin.domain.crypto.LocalTextResult
import com.example.qevin.domain.model.OutboxMessage
import com.example.qevin.domain.model.OutboxStatus
import com.example.qevin.domain.repository.OutboxRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import com.example.qevin.domain.model.OutboxFailureReason
@Singleton
class OutboxRepositoryImpl @Inject constructor(
    private val dao: OutboxDao,
    private val processor: OutboxProcessor,
    private val scheduler: OutboxScheduler,
    private val textProtector: LocalTextProtector
) : OutboxRepository {

    override fun start() = processor.start()

    override fun observe(conversationId: String, uid: String): Flow<List<OutboxMessage>> =
        dao.observe(conversationId, uid)
            .map { list -> list.map { it.toDomain() } }
            .flowOn(Dispatchers.IO)

    /**
     * Saves the message encrypted. If it cannot be encrypted this throws and
     * nothing is stored: plaintext is never written as a fallback.
     */
    override suspend fun enqueue(
        conversationId: String,
        senderUid: String,
        text: String
    ): String {
        val localId = UUID.randomUUID().toString()
        val protectedText = textProtector.protect(
            text = text,
            binding = OutboxBinding.of(localId, senderUid, conversationId)
        )
        dao.insert(
            OutboxMessageEntity(
                localId = localId,
                conversationId = conversationId,
                senderUid = senderUid,
                text = protectedText,
                createdAt = System.currentTimeMillis(),
                state = OutboxState.QUEUED
            )
        )
        processor.kick()
        scheduler.schedule()
        return localId
    }

    override suspend fun retry(localId: String) {
        dao.requeue(localId)
        processor.kick()
        scheduler.schedule()
    }

    override suspend fun discard(localId: String) {
        dao.deleteFailed(localId)
    }

    private suspend fun OutboxMessageEntity.toDomain(): OutboxMessage {
        val shown = when (val result = textProtector.reveal(text, OutboxBinding.of(this))) {
            is LocalTextResult.Revealed -> result.text
            // Corrupt, or its key is gone / busy. Never show the stored value.
            LocalTextResult.Unrecoverable,
            LocalTextResult.Unavailable -> UNREADABLE_TEXT
        }
        return OutboxMessage(
            localId = localId,
            conversationId = conversationId,
            senderUid = senderUid,
            text = shown,
            createdAt = createdAt,
            status = when (state) {
                OutboxState.FAILED -> OutboxStatus.FAILED
                OutboxState.SENT -> OutboxStatus.SENT
                else -> OutboxStatus.QUEUED
            },
            sentAt = sentAt,
            failureReason = if (state == OutboxState.FAILED) {
                failureReason
                    ?.let { name ->
                        runCatching { OutboxFailureReason.valueOf(name) }
                            .getOrDefault(OutboxFailureReason.UNKNOWN)
                    }
                    ?: OutboxFailureReason.UNKNOWN
            } else {
                null
            }
        )
    }

    private companion object {
        const val UNREADABLE_TEXT = "Message can't be shown"
    }
}