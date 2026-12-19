package com.example.qevin.domain.model

/** What is known about the stored backup without opening it. */
data class KeyBackupSummary(
    /** Fingerprint of the public key set the backup was made from. */
    val fingerprint: String,
    val updatedAt: Long?
)

object BackupPassphrase {
    const val MIN_LENGTH = 12
    const val MAX_LENGTH = 128

    fun isAcceptable(value: CharArray): Boolean =
        value.size in MIN_LENGTH..MAX_LENGTH && value.distinct().size >= 4
}

sealed interface BackupResult {
    data object Saved : BackupResult
    data object WeakPassphrase : BackupResult
    data object KeyNotReady : BackupResult
    data class Failed(val failure: KeyFailure) : BackupResult
}

sealed interface RestoreResult {
    data object Restored : RestoreResult

    /** Installed, but the backup is older than the published key. A reset is needed. */
    data object RestoredButOutdated : RestoreResult
    data object NoBackup : RestoreResult
    data object WrongPassphrase : RestoreResult

    /** This device already has a usable key. */
    data object NotAllowed : RestoreResult
    data class Failed(val failure: KeyFailure) : RestoreResult
}

/** What the background backup update did. */
enum class BackupSyncResult {
    NOT_ENABLED,
    UP_TO_DATE,
    UPDATED,
    PASSWORD_CHANGED_ELSEWHERE,
    KEY_NOT_READY,
    FAILED
}