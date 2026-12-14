package com.example.qevin.data.repository

import com.example.qevin.data.outbox.HiddenMessageDao
import com.example.qevin.data.outbox.HiddenMessageEntity
import com.example.qevin.domain.repository.HiddenMessageRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HiddenMessageRepositoryImpl @Inject constructor(
    private val dao: HiddenMessageDao
) : HiddenMessageRepository {

    override fun observeHidden(uid: String, conversationId: String): Flow<Set<String>> =
        dao.observeIds(uid, conversationId)
            .map { it.toSet() }
            .distinctUntilChanged()

    override suspend fun hide(
        uid: String,
        conversationId: String,
        messageId: String
    ): Result<Unit> = try {
        dao.insert(
            HiddenMessageEntity(
                userUid = uid,
                conversationId = conversationId,
                messageId = messageId,
                hiddenAt = System.currentTimeMillis()
            )
        )
        Result.success(Unit)
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        Result.failure(exception)
    }
}