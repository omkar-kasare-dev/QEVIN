package com.example.qevin.data.remote.model

import java.util.Date

/** users/{uid}/keys/backup */
data class KeyBackupDocument(
    var v: Long = 0L,
    var kdf: String = "",
    var iterations: Long = 0L,
    var salt: String = "",
    var ct: String = "",
    var fingerprint: String = "",
    var createdAt: Date? = null,
    var updatedAt: Date? = null
) {
    companion object {
        const val COLLECTION = "keys"
        const val BACKUP_ID = "backup"
    }
}