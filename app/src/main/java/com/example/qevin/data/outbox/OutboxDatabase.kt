package com.example.qevin.data.outbox

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [OutboxMessageEntity::class],
    version = 1,
    exportSchema = false
)
abstract class OutboxDatabase : RoomDatabase() {
    abstract fun outboxDao(): OutboxDao
}