package com.example.qevin.data.repository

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