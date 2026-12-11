package com.example.qevin.data.outbox

import androidx.room.migration.Migration

/**
 * Every schema change needs an entry here, plus a version bump in
 * [OutboxDatabase]. Never use destructive fallback: the table holds
 * messages the user has not sent yet.
 *
 * Template:
 *   val MIGRATION_1_2 = object : Migration(1, 2) {
 *       override fun migrate(db: SupportSQLiteDatabase) {
 *           db.execSQL("ALTER TABLE outbox_messages ADD COLUMN ... ")
 *       }
 *   }
 * then add it to ALL.
 */
object OutboxMigrations {
    val ALL: Array<Migration> = emptyArray()
}