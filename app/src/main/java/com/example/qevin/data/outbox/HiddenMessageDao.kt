package com.example.qevin.data.outbox

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface HiddenMessageDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: HiddenMessageEntity)

    @Query(
        "SELECT messageId FROM hidden_messages " +
                "WHERE userUid = :uid AND conversationId = :conversationId"
    )
    fun observeIds(uid: String, conversationId: String): Flow<List<String>>

    @Query("DELETE FROM hidden_messages WHERE userUid = :uid")
    suspend fun deleteAllFor(uid: String)
}