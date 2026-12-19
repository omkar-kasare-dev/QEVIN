package com.example.qevin.domain.model

enum class OutboxStatus {
    // Waiting to be sent, or being retried automatically.
    QUEUED,
    // Rejected for a reason a retry won't fix. The user decides.
    FAILED,
    // Stored on the server. Removed locally shortly after.
    SENT
}

/** Why a message was rejected for good. Never contains message content. */
enum class OutboxFailureReason {
    RECIPIENT_NO_KEY,
    MEMBERS_NO_KEY,
    RECIPIENT_KEY_INVALID,
    NOT_ALLOWED,
    UNSUPPORTED,
    UNREADABLE_LOCALLY,
    UNKNOWN
}

/** A message you wrote that may not be on the server yet. */
data class OutboxMessage(
    val localId: String,
    val conversationId: String,
    val senderUid: String,
    val text: String,
    val createdAt: Long,
    val status: OutboxStatus,
    val sentAt: Long? = null,
    // Set only while [status] is FAILED.
    val failureReason: OutboxFailureReason? = null
)