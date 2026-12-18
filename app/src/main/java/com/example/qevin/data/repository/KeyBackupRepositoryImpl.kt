package com.example.qevin.data.repository

import android.util.Log
import com.example.qevin.data.crypto.BackupFormat
import com.example.qevin.data.crypto.ImportResult
import com.example.qevin.data.crypto.TinkKeysetStore
import com.example.qevin.data.remote.FirestoreKeyBackupDataSource
import com.example.qevin.domain.model.BackupPassphrase
import com.example.qevin.domain.model.BackupResult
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
    private val remote: FirestoreKeyBackupDataSource,
    private val keyRepository: EncryptionKeyRepository
) : KeyBackupRepository {

    // One backup operation at a time.
    private val mutex = Mutex()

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
            try {
                when {
                    !BackupPassphrase.isAcceptable(passphrase) -> BackupResult.WeakPassphrase
                    keyRepository.status.value !is KeyStatus.Ready -> BackupResult.KeyNotReady
                    else -> {
                        val material = withContext(Dispatchers.IO) {
                            keyStore.exportBackup(uid, passphrase)
                        }
                        remote.save(
                            uid = uid,
                            salt = Base64.getEncoder().encodeToString(material.salt),
                            iterations = material.iterations,
                            ciphertext = Base64.getEncoder().encodeToString(material.ciphertext),
                            fingerprint = material.fingerprint
                        )
                        BackupResult.Saved
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w(TAG, "Backup failed: ${describe(exception)}")
                BackupResult.Failed(classify(exception))
            } finally {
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
        if (outcome == ImportResult.WrongPassphrase) return RestoreResult.WrongPassphrase

        // The restored key must match the published one to count as current.
        keyRepository.reevaluate(uid)
        return when (val after = keyRepository.status.value) {
            is KeyStatus.Ready -> RestoreResult.Restored
            is KeyStatus.ResetRequired -> RestoreResult.RestoredButOutdated
            is KeyStatus.Failed -> RestoreResult.Failed(after.failure)
            else -> RestoreResult.Failed(KeyFailure.UNKNOWN)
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