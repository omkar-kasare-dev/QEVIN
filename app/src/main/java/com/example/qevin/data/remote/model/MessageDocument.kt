package com.example.qevin.data.remote.model
/*
import com.example.qevin.domain.model.Message
import com.example.qevin.domain.model.MessageType
import java.util.Date

/**
 * Firestore representation of conversations/{id}/messages/{messageId}.
 * All properties have defaults so Firestore can deserialize the class.
 */
data class MessageDocument(

    var messageId: String = "",

    var senderId: String = "",

    var text: String = "",

    var type: String = MessageType.TEXT.value,

    var sentAt: Date? = null,

    var status: String = "",

    var deleted: Boolean = false,

    var deletedAt: Date? = null,
    var action: String = "",

    var targetUid: String = ""

) {

    /** Null for messages with no sender, which cannot be shown correctly. */
    fun toDomainOrNull(documentId: String, isPending: Boolean): Message? {
        if (senderId.isBlank()) return null

        return Message(
            id = documentId,
            senderId = senderId,
            text = text,
            type = MessageType.fromValue(type),
            sentAt = sentAt?.time,
            isPending = isPending,
            isDeleted = deleted,
            action = action.takeIf { it.isNotBlank() },
            targetUid = targetUid.takeIf { it.isNotBlank() }
        )
    }

    companion object {
        const val COLLECTION = "messages"
        const val FIELD_SENT_AT = "sentAt"
    }
}

 */

import com.example.qevin.domain.model.EncryptedPayload
import com.example.qevin.domain.model.Message
import com.example.qevin.domain.model.MessageType
import java.util.Date

/** The "enc" map of an encrypted text message. */
data class EncryptedPayloadDocument(
    var v: Long = 0L,
    var alg: String = "",
    var ct: String = "",
    var wraps: Map<String, String> = emptyMap()
)

/**
 * Firestore representation of conversations/{id}/messages/{messageId}.
 * All properties have defaults so Firestore can deserialize the class.
 */
data class MessageDocument(

    var messageId: String = "",

    var senderId: String = "",

    var type: String = MessageType.TEXT.value,

    var sentAt: Date? = null,

    var status: String = "",

    var deleted: Boolean = false,

    var deletedAt: Date? = null,

    var action: String = "",

    var targetUid: String = "",

    var enc: EncryptedPayloadDocument? = null

) {

    /** Null for messages with no sender, which cannot be shown correctly. */
    fun toStoredOrNull(documentId: String, isPending: Boolean): StoredMessage? {
        if (senderId.isBlank()) return null

        val message = Message(
            id = documentId,
            senderId = senderId,
            text = "", // filled in after decryption
            type = MessageType.fromValue(type),
            sentAt = sentAt?.time,
            isPending = isPending,
            isDeleted = deleted,
            action = action.takeIf { it.isNotBlank() },
            targetUid = targetUid.takeIf { it.isNotBlank() }
        )

        val payload = enc
            ?.takeIf { it.ct.isNotBlank() && it.wraps.isNotEmpty() }
            ?.let {
                EncryptedPayload(
                    version = it.v.toInt(),
                    algorithm = it.alg,
                    ciphertext = it.ct,
                    wraps = it.wraps
                )
            }

        return StoredMessage(message, payload)
    }

    fun toDomainOrNull(documentId: String, isPending: Boolean): Message? =
        toStoredOrNull(documentId, isPending)?.message

    companion object {
        const val COLLECTION = "messages"
        const val FIELD_SENT_AT = "sentAt"
    }
}