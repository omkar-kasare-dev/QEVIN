package com.example.qevin.domain.repository

import com.example.qevin.domain.model.KeyStatus
import kotlinx.coroutines.flow.StateFlow

interface EncryptionKeyRepository {

    val status: StateFlow<KeyStatus>

    /**
     * Makes sure this device has a key that matches the published one. Creates
     * and publishes a key only when the account has none. NEVER replaces an
     * existing published key: it reports ResetRequired instead. Needs a connection.
     */
    suspend fun ensureKeys(uid: String)

    /**
     * Creates a new key and replaces the published one. Call only after
     * explicit user confirmation. Messages encrypted for the old key become
     * unreadable on this device.
     */
    suspend fun confirmReset(uid: String)

    /** Forgets the in-memory state (sign-out). Keys on disk are kept. */
    fun clear()

    /** Checks the key again even if it was already settled (for example after a restore). */
    suspend fun reevaluate(uid: String)
}