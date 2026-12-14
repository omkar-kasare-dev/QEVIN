package com.example.qevin.data.outbox

import androidx.room.Entity

/** A message the user removed from their own view. Never sent to the server. */
@Entity(
    tableName = "hidden_messages",
    primaryKeys = ["userUid", "conversationId", "messageId"]
)
data class HiddenMessageEntity(
    val userUid: String,
    val conversationId: String,
    val messageId: String,
    val hiddenAt: Long
)