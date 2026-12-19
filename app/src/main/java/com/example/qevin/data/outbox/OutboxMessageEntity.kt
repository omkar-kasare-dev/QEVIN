package com.example.qevin.data.outbox

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object OutboxState {
    /** Waiting to be sent, or being retried automatically. */
    const val QUEUED = "QUEUED"

    /** Rejected for a reason a retry won't fix by itself. The user decides. */
    const val FAILED = "FAILED"

    /** Stored on the server. Removed shortly after. */
    const val SENT = "SENT"
}

/**
 * A message you wrote that may not be on the server yet. [localId] is also
 * the Firestore message ID, so a repeated send can never create a duplicate.
 */
@Entity(
    tableName = "outbox_messages",
    indices = [Index("conversationId"), Index("senderUid")]
)
data class OutboxMessageEntity(
    @PrimaryKey val localId: String,
    val conversationId: String,
    val senderUid: String,
    val text: String,
    val createdAt: Long,
    val state: String,
    val sentAt: Long? = null,
    // Why a FAILED message could not be sent (an OutboxFailureReason name). Null otherwise.
    val failureReason: String? = null
)