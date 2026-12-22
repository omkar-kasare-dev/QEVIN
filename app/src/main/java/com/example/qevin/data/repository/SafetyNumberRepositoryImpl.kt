package com.example.qevin.data.repository

import android.util.Log
import com.example.qevin.data.crypto.SafetyNumberCalculator
import com.example.qevin.data.local.VerifiedContactStore
import com.example.qevin.domain.model.KeyStatus
import com.example.qevin.domain.model.SafetyNumberResult
import com.example.qevin.domain.repository.EncryptionKeyRepository
import com.example.qevin.domain.repository.SafetyNumberRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SafetyNumberRepositoryImpl @Inject constructor(
    private val directory: PublicKeyDirectory,
    private val keyRepository: EncryptionKeyRepository,
    private val store: VerifiedContactStore
) : SafetyNumberRepository {

    override suspend fun load(myUid: String, otherUid: String): SafetyNumberResult =
        withContext(Dispatchers.IO) {
            if (myUid.isBlank() || otherUid.isBlank() || myUid == otherUid) {
                return@withContext SafetyNumberResult.NotAvailable
            }
            if (keyRepository.status.value !is KeyStatus.Ready) {
                return@withContext SafetyNumberResult.EncryptionNotReady
            }

            try {
                // Always read from the server: the number must reflect the key
                // other people are really encrypting to.
                val keys = directory.lookup(listOf(myUid, otherUid), maxAgeMs = 0L)

                val mine = keys[myUid] as? KeyLookup.Found
                    ?: return@withContext SafetyNumberResult.EncryptionNotReady
                val myKey = SafetyNumberCalculator.currentKeyBytes(mine.bytes)
                    ?: return@withContext SafetyNumberResult.EncryptionNotReady

                val theirs = when (val found = keys[otherUid]) {
                    is KeyLookup.Found -> found
                    KeyLookup.Missing -> return@withContext SafetyNumberResult.ContactHasNoKey
                    KeyLookup.Invalid -> return@withContext SafetyNumberResult.ContactKeyInvalid
                    null -> return@withContext SafetyNumberResult.Failed
                }
                val theirKey = SafetyNumberCalculator.currentKeyBytes(theirs.bytes)
                    ?: return@withContext SafetyNumberResult.ContactKeyInvalid

                val digits = SafetyNumberCalculator.combined(myUid, myKey, otherUid, theirKey)

                val stored = store.get(myUid, otherUid)
                if (stored != null && stored != digits) {
                    // A key changed since you verified: the mark no longer applies.
                    store.clear(myUid, otherUid)
                }

                SafetyNumberResult.Ready(digits, isVerified = stored == digits)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: FirebaseFirestoreException) {
                Log.w(TAG, "Safety number lookup failed: Firestore ${exception.code}")
                SafetyNumberResult.NetworkError
            } catch (exception: Exception) {
                Log.w(TAG, "Safety number failed: ${exception.javaClass.simpleName}")
                SafetyNumberResult.Failed
            }
        }

    override suspend fun markVerified(myUid: String, otherUid: String, digits: String) {
        withContext(Dispatchers.IO) { store.save(myUid, otherUid, digits) }
    }

    override suspend fun clearVerified(myUid: String, otherUid: String) {
        withContext(Dispatchers.IO) { store.clear(myUid, otherUid) }
    }

    override suspend fun clearAllVerified(myUid: String) {
        withContext(Dispatchers.IO) { store.clearAll(myUid) }
    }

    private companion object {
        const val TAG = "QEVIN_E2EE"
    }
}