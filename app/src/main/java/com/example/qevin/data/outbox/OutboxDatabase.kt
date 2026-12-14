package com.example.qevin.data.outbox

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [OutboxMessageEntity::class, HiddenMessageEntity::class],
    version = 2,
    exportSchema = true
)
abstract class OutboxDatabase : RoomDatabase() {
    abstract fun outboxDao(): OutboxDao
    abstract fun hiddenMessageDao(): HiddenMessageDao
}