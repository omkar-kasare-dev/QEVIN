package com.example.qevin.domain.crypto

import com.example.qevin.domain.model.EncryptedPayload

/** Everything a ciphertext is bound to. A mismatch makes decryption fail. */
data class MessageContext(
    val conversationId: String,
    val messageId: String,
    val senderUid: String
)

/** A recipient's published public keyset (serialized, no secrets). */
class RecipientKey(val uid: String, val publicKeyset: ByteArray)

enum class DecryptFailure { UNSUPPORTED_FORMAT, NO_KEY_FOR_THIS_USER, FAILED }

sealed interface DecryptResult {
    data class Success(val text: String) : DecryptResult
    data class Failure(val reason: DecryptFailure) : DecryptResult
}

interface MessageCipher {

    /**
     * Encrypts [plaintext] for the sender and every recipient. Throws
     * [EncryptionNotReadyException] (transient) if this device's key is not
     * ready, or [RecipientKeyInvalidException] for an unusable recipient key.
     */
    suspend fun encrypt(
        context: MessageContext,
        plaintext: String,
        recipients: Map<String, RecipientKey>
    ): EncryptedPayload

    /** Never throws for bad data: failures come back as [DecryptResult.Failure]. */
    suspend fun decrypt(
        context: MessageContext,
        myUid: String,
        payload: EncryptedPayload
    ): DecryptResult
}