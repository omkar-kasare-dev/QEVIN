package com.example.qevin.data.remote.model

import java.util.Date

/** users/{uid}/keys/current */
data class PublicKeyDocument(
    var publicKeyset: String = "",
    var fingerprint: String = "",
    var algorithm: String = "",
    var generation: Long = 0L,
    var createdAt: Date? = null,
    var updatedAt: Date? = null
) {
    companion object {
        const val COLLECTION = "keys"
        const val CURRENT_ID = "current"
        const val ALGORITHM = "hpke-x25519-aes128gcm-v1"
    }
}