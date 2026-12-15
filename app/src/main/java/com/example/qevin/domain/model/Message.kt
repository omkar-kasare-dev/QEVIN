package com.example.qevin.domain.model

data class Message(
    val id: String,
    val senderId: String,
    val text: String,
    val type: MessageType,
    // Null only briefly, while the server timestamp is still pending.
    val sentAt: Long?,
    // True until the server has confirmed the write.
    val isPending: Boolean = false,

    // Soft-deleted by its sender. The text is cleared on the server.
    val isDeleted: Boolean = false,
    // System messages only: "added", "removed" or "made_admin", and who it is about.
    val action: String? = null,
    val targetUid: String? = null
)