package com.example.qevin.data.outbox

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface OutboxDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: OutboxMessageEntity)

    @Query(
        "SELECT * FROM outbox_messages " +
                "WHERE conversationId = :conversationId AND senderUid = :uid " +
                "ORDER BY createdAt, localId"
    )
    fun observe(conversationId: String, uid: String): Flow<List<OutboxMessageEntity>>

    @Query(
        "SELECT * FROM outbox_messages " +
                "WHERE senderUid = :uid AND state = 'QUEUED' " +
                "ORDER BY createdAt, localId"
    )
    suspend fun getQueued(uid: String): List<OutboxMessageEntity>

    @Query("UPDATE outbox_messages SET state = 'SENT', sentAt = :now WHERE localId = :localId")
    suspend fun markSent(localId: String, now: Long)

    @Query(
        "UPDATE outbox_messages SET state = 'FAILED', failureReason = :reason " +
                "WHERE localId = :localId"
    )
    suspend fun markFailed(localId: String, reason: String?)

    @Query(
        "UPDATE outbox_messages SET state = 'QUEUED', failureReason = NULL " +
                "WHERE localId = :localId AND state = 'FAILED'"
    )
    suspend fun requeue(localId: String)

    @Query("DELETE FROM outbox_messages WHERE localId = :localId AND state = 'FAILED'")
    suspend fun deleteFailed(localId: String)

    @Query("DELETE FROM outbox_messages WHERE state = 'SENT' AND sentAt < :before")
    suspend fun purgeSent(before: Long)

    //
    // Rows written before the outbox text was encrypted.
    @Query("SELECT * FROM outbox_messages WHERE text NOT LIKE 'e1:%'")
    suspend fun getLegacyRows(): List<OutboxMessageEntity>

    @Query(
        "UPDATE outbox_messages SET text = :protectedText " +
                "WHERE localId = :localId AND text NOT LIKE 'e1:%'"
    )
    suspend fun replaceLegacyText(localId: String, protectedText: String)

    @Query("DELETE FROM outbox_messages WHERE senderUid = :uid")
    suspend fun deleteAllFor(uid: String)
}