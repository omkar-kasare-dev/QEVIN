package com.example.qevin.domain.repository

import com.example.qevin.domain.model.BackupResult
import com.example.qevin.domain.model.BackupSyncResult
import com.example.qevin.domain.model.KeyBackupSummary
import com.example.qevin.domain.model.RestoreResult
import kotlinx.coroutines.flow.StateFlow

interface KeyBackupRepository {

    /** Increases whenever the stored backup or the automatic-update setting changes. */
    val revision: StateFlow<Long>

    /** The stored backup's fingerprint and time, or null when there is none. Reads the server. */
    suspend fun fetchSummary(uid: String): Result<KeyBackupSummary?>

    /**
     * Encrypts the local keyset under [passphrase] and uploads it. Also turns on
     * automatic updates. Clears [passphrase] when done.
     */
    suspend fun save(uid: String, passphrase: CharArray): BackupResult

    /**
     * Restores the backup onto this device and turns on automatic updates. Only
     * allowed when this device has no usable key. Clears [passphrase] when done.
     */
    suspend fun restore(uid: String, passphrase: CharArray): RestoreResult

    suspend fun isAutoUpdateEnabled(uid: String): Boolean

    suspend fun disableAutoUpdate(uid: String)

    /** Brings the stored backup up to date with the current key, without the password. */
    suspend fun syncIfNeeded(uid: String): BackupSyncResult

    /** True when the "back up your messages" reminder may be shown again. */
    suspend fun isReminderDue(uid: String): Boolean

    suspend fun snoozeReminder(uid: String)
}