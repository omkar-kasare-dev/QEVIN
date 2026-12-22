package com.example.qevin.domain.model

/** A decrypted message found in this device's memory. Never stored or logged. */
data class MessageSearchHit(
    val conversationId: String,
    val messageId: String,
    val senderId: String,
    val text: String,
    val sentAt: Long?
)