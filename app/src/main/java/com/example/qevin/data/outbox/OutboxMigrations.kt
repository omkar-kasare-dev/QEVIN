package com.example.qevin.data.outbox

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Every schema change needs an entry here, plus a version bump in
 * [OutboxDatabase]. Never use destructive fallback: the outbox table holds
 * messages the user has not sent yet.
 */
object OutboxMigrations {

    /** Adds the table for "delete for me only". The outbox table is untouched. */
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `hidden_messages` (" +
                        "`userUid` TEXT NOT NULL, " +
                        "`conversationId` TEXT NOT NULL, " +
                        "`messageId` TEXT NOT NULL, " +
                        "`hiddenAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`userUid`, `conversationId`, `messageId`))"
            )
        }
    }

    /** Adds the reason a message could not be sent. Existing rows keep NULL. */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `outbox_messages` ADD COLUMN `failureReason` TEXT")
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
}