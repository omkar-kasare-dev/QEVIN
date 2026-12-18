package com.example.qevin.data.repository


import android.util.Log
import com.example.qevin.data.crypto.KeyFingerprint
import com.example.qevin.data.crypto.LocalPublicKey
import com.example.qevin.data.crypto.TinkKeysetStore
import com.example.qevin.data.crypto.TinkKeysetStore.LoadResult
import com.example.qevin.data.remote.FirestorePublicKeyDataSource
import com.example.qevin.data.remote.model.PublicKeyDocument
import com.example.qevin.domain.model.KeyFailure
import com.example.qevin.domain.model.KeyStatus
import com.example.qevin.domain.model.ResetReason
import com.example.qevin.domain.repository.EncryptionKeyRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.GeneralSecurityException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EncryptionKeyRepositoryImpl @Inject constructor(
    private val keyStore: TinkKeysetStore,
    private val remote: FirestorePublicKeyDataSource
) : EncryptionKeyRepository {

    private val _status = MutableStateFlow<KeyStatus>(KeyStatus.Idle)
    override val status: StateFlow<KeyStatus> = _status.asStateFlow()

    // One key operation at a time.
    private val mutex = Mutex()
    private var settledUid: String? = null

    override suspend fun ensureKeys(uid: String) = runCheck(uid, force = false)

    override suspend fun reevaluate(uid: String) = runCheck(uid, force = true)

    private suspend fun runCheck(uid: String, force: Boolean) = mutex.withLock {
        // Ready and ResetRequired are settled for this user; Failed is retried.
        val current = _status.value
        if (!force && settledUid == uid &&
            (current is KeyStatus.Ready || current is KeyStatus.ResetRequired)
        ) {
            return@withLock
        }

        _status.value = KeyStatus.Working
        _status.value = try {
            evaluate(uid)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.w(TAG, "Key check failed: ${describe(exception)}")
            KeyStatus.Failed(classify(exception))
        }
        settledUid = uid.takeIf { _status.value !is KeyStatus.Failed }
    }

    override suspend fun confirmReset(uid: String) = mutex.withLock {
        _status.value = KeyStatus.Working
        _status.value = try {
            val key = withContext(Dispatchers.IO) { keyStore.reset(uid) }
            remote.replace(uid, key.base64, key.fingerprint)
            KeyStatus.Ready(key.fingerprint)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            // The new local key may exist while the server still has the old
            // one. The next check then reports ResetRequired again.
            Log.w(TAG, "Key reset failed: ${describe(exception)}")
            KeyStatus.Failed(classify(exception))
        }
        settledUid = uid.takeIf { _status.value is KeyStatus.Ready }
    }

    override fun clear() {
        settledUid = null
        _status.value = KeyStatus.Idle
    }

    private suspend fun evaluate(uid: String): KeyStatus {
        val local = withContext(Dispatchers.IO) { keyStore.load(uid) }
        val server = remote.fetch(uid)

        return when (local) {
            LoadResult.Missing ->
                if (server == null) {
                    generateAndPublish(uid)
                } else {
                    KeyStatus.ResetRequired(ResetReason.LOCAL_KEY_MISSING)
                }

            LoadResult.Unreadable ->
                if (server == null) {
                    // Nothing is published, so nothing is being replaced.
                    withContext(Dispatchers.IO) { keyStore.delete(uid) }
                    generateAndPublish(uid)
                } else {
                    KeyStatus.ResetRequired(ResetReason.LOCAL_KEY_UNREADABLE)
                }

            is LoadResult.Found ->
                if (server == null) publish(uid, local.key) else compare(local.key, server)
        }
    }

    private suspend fun generateAndPublish(uid: String): KeyStatus {
        val key = withContext(Dispatchers.IO) { keyStore.generate(uid) }
        return publish(uid, key)
    }

    /** Creates the published key only if still absent; never overwrites. */
    private suspend fun publish(uid: String, key: LocalPublicKey): KeyStatus {
        if (remote.createIfAbsent(uid, key.base64, key.fingerprint)) {
            return KeyStatus.Ready(key.fingerprint)
        }
        // Another device published first.
        val server = remote.fetch(uid)
        return if (server == null) {
            KeyStatus.Failed(KeyFailure.UNKNOWN)
        } else {
            compare(key, server)
        }
    }

    private fun compare(local: LocalPublicKey, server: PublicKeyDocument): KeyStatus {
        val serverFingerprint = KeyFingerprint.ofBase64(server.publicKeyset)
        return if (serverFingerprint == local.fingerprint) {
            KeyStatus.Ready(local.fingerprint)
        } else {
            KeyStatus.ResetRequired(ResetReason.SERVER_KEY_DIFFERS)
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