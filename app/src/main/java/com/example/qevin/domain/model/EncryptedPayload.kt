package com.example.qevin.domain.model

/** What is stored in place of message text. Contains no plaintext. */
data class EncryptedPayload(
    val version: Int,
    val algorithm: String,
    /** Base64 of nonce + AES-GCM ciphertext + tag. */
    val ciphertext: String,
    /** uid -> base64 of the mOutBoessage key wrapped for that user. */
    val wraps: Map<String, String>
) {
    companion object {
        const val VERSION = 1
        const val ALGORITHM = "hpke-x25519-aes128gcm+aes256gcm-v1"
    }
}