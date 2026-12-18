package com.example.qevin.domain.repository

import com.example.qevin.domain.model.BackupResult
import com.example.qevin.domain.model.KeyBackupSummary
import com.example.qevin.domain.model.RestoreResult

interface KeyBackupRepository {

    /** The stored backup's fingerprint and time, or null when there is none. Reads the server. */
    suspend fun fetchSummary(uid: String): Result<KeyBackupSummary?>

    /** Encrypts the local keyset under [passphrase] and uploads it. Clears [passphrase] when done. */
    suspend fun save(uid: String, passphrase: CharArray): BackupResult

    /**
     * Restores the backup onto this device. Only allowed when this device has
     * no usable key. Clears [passphrase] when done.
     */
    suspend fun restore(uid: String, passphrase: CharArray): RestoreResult
}