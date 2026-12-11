package com.example.qevin.data.repository

import com.example.qevin.data.outbox.OutboxDao
import com.example.qevin.data.outbox.OutboxMessageEntity
import com.example.qevin.data.outbox.OutboxProcessor
import com.example.qevin.data.outbox.OutboxScheduler
import com.example.qevin.data.outbox.OutboxState
import com.example.qevin.domain.model.OutboxMessage
import com.example.qevin.domain.model.OutboxStatus
import com.example.qevin.domain.repository.OutboxRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OutboxRepositoryImpl @Inject constructor(
    private val dao: OutboxDao,
    private val processor: OutboxProcessor,
    private val scheduler: OutboxScheduler
) : OutboxRepository {

    override fun start() = processor.start()

    override fun observe(conversationId: String, uid: String): Flow<List<OutboxMessage>> =
        dao.observe(conversationId, uid).map { list -> list.map { it.toDomain() } }

    override suspend fun enqueue(
        conversationId: String,
        senderUid: String,
        text: String
    ): String {
        val localId = UUID.randomUUID().toString()
        dao.insert(
            OutboxMessageEntity(
                localId = localId,
                conversationId = conversationId,
                senderUid = senderUid,
                text = text,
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

    private fun OutboxMessageEntity.toDomain(): OutboxMessage = OutboxMessage(
        localId = localId,
        conversationId = conversationId,
        senderUid = senderUid,
        text = text,
        createdAt = createdAt,
        status = when (state) {
            OutboxState.FAILED -> OutboxStatus.FAILED
            OutboxState.SENT -> OutboxStatus.SENT
            else -> OutboxStatus.QUEUED
        },
        sentAt = sentAt
    )
}