package com.example.qevin.domain.model

/** State of this device's end-to-end encryption key for the signed-in user. */
sealed interface KeyStatus {

    /** No signed-in user, or not checked yet. */
    data object Idle : KeyStatus

    /** Checking, generating or resetting. */
    data object Working : KeyStatus

    /** Local private key exists and matches the published public key. */
    data class Ready(val fingerprint: String) : KeyStatus

    /** The user must explicitly confirm before a new key is created. */
    data class ResetRequired(val reason: ResetReason) : KeyStatus

    /** Temporary problem. The check is retried when the connection returns. */
    data class Failed(val failure: KeyFailure) : KeyStatus
}

enum class ResetReason {
    /** The server has a key for this account but this device has no private key. */
    LOCAL_KEY_MISSING,

    /** A local keyset exists but cannot be opened (for example the Keystore key is gone). */
    LOCAL_KEY_UNREADABLE,

    /** This device has a key, but the published key is a different one. */
    SERVER_KEY_DIFFERS
}

enum class KeyFailure { NETWORK, SERVER_REJECTED, DEVICE_KEYSTORE, UNKNOWN }