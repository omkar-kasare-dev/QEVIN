package com.example.qevin.data.repository

import android.util.Log
import com.example.qevin.data.crypto.BackupFormat
import com.example.qevin.data.crypto.BackupMaterial
import com.example.qevin.data.crypto.BackupUnlock
import com.example.qevin.data.crypto.BackupUnlockStore
import com.example.qevin.data.crypto.ImportResult
import com.example.qevin.data.crypto.TinkKeysetStore
import com.example.qevin.data.local.BackupReminderStore
import com.example.qevin.data.remote.FirestoreKeyBackupDataSource
import com.example.qevin.domain.model.BackupPassphrase
import com.example.qevin.domain.model.BackupResult
import com.example.qevin.domain.model.BackupSyncResult
import com.example.qevin.domain.model.KeyBackupSummary
import com.example.qevin.domain.model.KeyFailure
import com.example.qevin.domain.model.KeyStatus
import com.example.qevin.domain.model.ResetReason
import com.example.qevin.domain.model.RestoreResult
import com.example.qevin.domain.repository.EncryptionKeyRepository
import com.example.qevin.domain.repository.KeyBackupRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.GeneralSecurityException
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class KeyBackupRepositoryImpl @Inject constructor(
    private val keyStore: TinkKeysetStore,
    private val unlockStore: BackupUnlockStore,
    private val reminders: BackupReminderStore,
    private val remote: FirestoreKeyBackupDataSource,
    private val keyRepository: EncryptionKeyRepository
) : KeyBackupRepository {

    // One backup operation at a time.
    private val mutex = Mutex()

    private val _revision = MutableStateFlow(0L)
    override val revision: StateFlow<Long> = _revision.asStateFlow()

    private fun bump() {
        _revision.update { it + 1 }
    }

    override suspend fun fetchSummary(uid: String): Result<KeyBackupSummary?> =
        try {
            Result.success(
                remote.fetch(uid)?.let {
                    KeyBackupSummary(fingerprint = it.fingerprint, updatedAt = it.updatedAt?.time)
                }
            )
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.w(TAG, "Backup check failed: ${describe(exception)}")
            Result.failure(exception)
        }

    override suspend fun save(uid: String, passphrase: CharArray): BackupResult =
        mutex.withLock {
            var material: BackupMaterial? = null
            try {
                when {
                    !BackupPassphrase.isAcceptable(passphrase) -> BackupResult.WeakPassphrase
                    keyRepository.status.value !is KeyStatus.Ready -> BackupResult.KeyNotReady
                    else -> {
                        val sealed = withContext(Dispatchers.IO) {
                            keyStore.exportBackup(uid, passphrase)
                        }
                        material = sealed

                        remote.save(
                            uid = uid,
                            salt = Base64.getEncoder().encodeToString(sealed.salt),
                            iterations = sealed.iterations,
                            ciphertext = Base64.getEncoder().encodeToString(sealed.ciphertext),
                            fingerprint = sealed.fingerprint
                        )
                        rememberUnlock(uid, sealed.toUnlock())
                        bump()
                        BackupResult.Saved
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w(TAG, "Backup failed: ${describe(exception)}")
                BackupResult.Failed(classify(exception))
            } finally {
                material?.wipe()
                passphrase.fill('\u0000')
            }
        }

    override suspend fun restore(uid: String, passphrase: CharArray): RestoreResult =
        mutex.withLock {
            try {
                runRestore(uid, passphrase)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w(TAG, "Restore failed: ${describe(exception)}")
                RestoreResult.Failed(classify(exception))
            } finally {
                passphrase.fill('\u0000')
            }
        }

    private suspend fun runRestore(uid: String, passphrase: CharArray): RestoreResult {
        // Only when this device has nothing usable to lose.
        val status = keyRepository.status.value
        val allowed = status is KeyStatus.ResetRequired &&
                status.reason != ResetReason.SERVER_KEY_DIFFERS
        if (!allowed) return RestoreResult.NotAllowed

        val document = remote.fetch(uid) ?: return RestoreResult.NoBackup

        val valid = document.v == BackupFormat.VERSION &&
                document.kdf == BackupFormat.KDF &&
                document.iterations in BackupFormat.MIN_ITERATIONS.toLong()..BackupFormat.MAX_ITERATIONS.toLong() &&
                document.salt.isNotBlank() &&
                document.ct.isNotBlank()
        if (!valid) return RestoreResult.Failed(KeyFailure.UNKNOWN)

        val salt: ByteArray
        val ciphertext: ByteArray
        try {
            salt = Base64.getDecoder().decode(document.salt)
            ciphertext = Base64.getDecoder().decode(document.ct)
        } catch (exception: IllegalArgumentException) {
            return RestoreResult.Failed(KeyFailure.UNKNOWN)
        }

        val outcome = withContext(Dispatchers.IO) {
            keyStore.importBackup(
                uid = uid,
                salt = salt,
                iterations = document.iterations.toInt(),
                ciphertext = ciphertext,
                passphrase = passphrase
            )
        }

        val installed = when (outcome) {
            ImportResult.WrongPassphrase -> return RestoreResult.WrongPassphrase
            is ImportResult.Installed -> outcome
        }

        // The user just typed the password, so automatic updates can be turned on.
        try {
            rememberUnlock(uid, installed.unlock)
        } finally {
            installed.unlock.wipe()
        }
        bump()

        // The restored key must match the published one to count as current.
        keyRepository.reevaluate(uid)
        return when (val after = keyRepository.status.value) {
            is KeyStatus.Ready -> RestoreResult.Restored
            is KeyStatus.ResetRequired -> RestoreResult.RestoredButOutdated
            is KeyStatus.Failed -> RestoreResult.Failed(after.failure)
            else -> RestoreResult.Failed(KeyFailure.UNKNOWN)
        }
    }

    override suspend fun isAutoUpdateEnabled(uid: String): Boolean =
        withContext(Dispatchers.IO) { unlockStore.isEnabled(uid) }

    override suspend fun disableAutoUpdate(uid: String) {
        withContext(Dispatchers.IO) { unlockStore.clear(uid) }
        bump()
    }

    override suspend fun syncIfNeeded(uid: String): BackupSyncResult = mutex.withLock {
        var unlock: BackupUnlock? = null
        try {
            when (val found = withContext(Dispatchers.IO) { unlockStore.load(uid) }) {
                BackupUnlockStore.LoadResult.None ->
                    return@withLock BackupSyncResult.NOT_ENABLED

                BackupUnlockStore.LoadResult.Unreadable -> {
                    // It can't be opened any more (for example the Keystore key was
                    // replaced): the password is needed again.
                    withContext(Dispatchers.IO) { unlockStore.clear(uid) }
                    bump()
                    return@withLock BackupSyncResult.NOT_ENABLED
                }

                is BackupUnlockStore.LoadResult.Found -> unlock = found.unlock
            }
            val current = unlock ?: return@withLock BackupSyncResult.NOT_ENABLED

            if (keyRepository.status.value !is KeyStatus.Ready) {
                return@withLock BackupSyncResult.KEY_NOT_READY
            }
            val local = (withContext(Dispatchers.IO) { keyStore.load(uid) }
                    as? TinkKeysetStore.LoadResult.Found)?.key
                ?: return@withLock BackupSyncResult.KEY_NOT_READY

            val saltText = Base64.getEncoder().encodeToString(current.salt)
            val document = remote.fetch(uid)
            if (document != null) {
                // Another device chose a new password: our stored key no longer fits.
                if (document.salt != saltText) return@withLock passwordChangedElsewhere(uid)
                if (document.fingerprint == local.fingerprint) {
                    return@withLock BackupSyncResult.UP_TO_DATE
                }
            }

            val material = withContext(Dispatchers.IO) {
                keyStore.exportBackupWithKey(uid, current)
            }
            try {
                val written = remote.updateKeepingSalt(
                    uid = uid,
                    salt = saltText,
                    iterations = material.iterations,
                    ciphertext = Base64.getEncoder().encodeToString(material.ciphertext),
                    fingerprint = material.fingerprint
                )
                if (!written) return@withLock passwordChangedElsewhere(uid)
            } finally {
                material.wipe()
            }

            bump()
            BackupSyncResult.UPDATED
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.w(TAG, "Backup update failed: ${describe(exception)}")
            BackupSyncResult.FAILED
        } finally {
            unlock?.wipe()
        }
    }

    private suspend fun passwordChangedElsewhere(uid: String): BackupSyncResult {
        withContext(Dispatchers.IO) { unlockStore.clear(uid) }
        bump()
        return BackupSyncResult.PASSWORD_CHANGED_ELSEWHERE
    }

    override suspend fun isReminderDue(uid: String): Boolean =
        withContext(Dispatchers.IO) { reminders.isDue(uid) }

    override suspend fun snoozeReminder(uid: String) {
        withContext(Dispatchers.IO) { reminders.snooze(uid) }
    }

    /** Never fails the backup itself: without it, only automatic updates are unavailable. */
    private suspend fun rememberUnlock(uid: String, unlock: BackupUnlock) {
        try {
            withContext(Dispatchers.IO) { unlockStore.save(uid, unlock) }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.w(TAG, "Could not turn on automatic updates: ${describe(exception)}")
            withContext(Dispatchers.IO) { unlockStore.clear(uid) }
        }
    }

    private fun classify(exception: Exception): KeyFailure = when (exception) {
        is FirebaseFirestoreException ->
            if (exception.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                KeyFailure.SERVER_REJECTED
            } else {
                KeyFailure.NETWORK
            }
        is GeneralSecurityException, is IOException -> KeyFailure.DEVICE_KEYSTORE
        else -> KeyFailure.UNKNOWN
    }

    // Class name and Firestore code only: never message text.
    private fun describe(exception: Exception): String =
        if (exception is FirebaseFirestoreException) {
            "Firestore ${exception.code}"
        } else {
            exception.javaClass.simpleName
        }

    private companion object {
        const val TAG = "QEVIN_E2EE"
    }
}