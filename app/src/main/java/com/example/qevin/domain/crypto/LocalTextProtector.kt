package com.example.qevin.domain.crypto

/**
 * Protects message text stored on this device (the unsent-message queue).
 * The result is bound to [binding]: it only opens with the same binding.
 */
interface LocalTextProtector {

    /** Returns an opaque string that is safe to store. Throws if protection fails. */
    suspend fun protect(text: String, binding: String): String

    /** Never throws for bad data. */
    suspend fun reveal(stored: String, binding: String): LocalTextResult
}

sealed interface LocalTextResult {
    data class Revealed(val text: String) : LocalTextResult

    /** The stored value is corrupt, tampered with, or its key is gone. Retrying cannot help. */
    data object Unrecoverable : LocalTextResult

    /** The key could not be opened right now (for example the Keystore is busy). Retry later. */
    data object Unavailable : LocalTextResult
}