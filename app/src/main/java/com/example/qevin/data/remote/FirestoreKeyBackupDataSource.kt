package com.example.qevin.data.remote

import android.util.Log
import com.example.qevin.data.remote.model.KeyBackupDocument
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FirestoreKeyBackupDataSource @Inject constructor(
    private val firestore: FirebaseFirestore
) {

    private fun reference(uid: String): DocumentReference {
        require(uid.isNotBlank()) { "User ID cannot be empty." }
        return firestore.collection("users").document(uid)
            .collection(KeyBackupDocument.COLLECTION)
            .document(KeyBackupDocument.BACKUP_ID)
    }

    /**
     * The stored backup, read from the SERVER. Null when there is none. A
     * document that exists but cannot be parsed comes back with blank fields.
     */
    suspend fun fetch(uid: String): KeyBackupDocument? {
        val snapshot = reference(uid).get(Source.SERVER).await()
        if (!snapshot.exists()) return null
        return try {
            snapshot.toObject(KeyBackupDocument::class.java) ?: KeyBackupDocument()
        } catch (exception: RuntimeException) {
            Log.w(TAG, "Backup document is malformed")
            KeyBackupDocument()
        }
    }

    /** Creates the backup, or replaces its encrypted contents. */
    suspend fun save(
        uid: String,
        salt: String,
        iterations: Int,
        ciphertext: String,
        fingerprint: String
    ) {
        val ref = reference(uid)
        firestore.runTransaction { transaction ->
            val existing = transaction.get(ref)
            val fields = mapOf<String, Any>(
                "v" to 1L,
                "kdf" to "pbkdf2-hmac-sha256",
                "iterations" to iterations.toLong(),
                "salt" to salt,
                "ct" to ciphertext,
                "fingerprint" to fingerprint,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!existing.exists()) {
                transaction.set(ref, fields + ("createdAt" to FieldValue.serverTimestamp()))
            } else {
                transaction.update(ref, fields)
            }
            Unit
        }.await()
    }


    /**
     * Writes a new encrypted copy only if the stored backup still uses [salt]
     * (or there is no backup). A different salt means the password was changed
     * elsewhere: nothing is written and false is returned.
     */
    suspend fun updateKeepingSalt(
        uid: String,
        salt: String,
        iterations: Int,
        ciphertext: String,
        fingerprint: String
    ): Boolean {
        val ref = reference(uid)
        return firestore.runTransaction { transaction ->
            val existing = transaction.get(ref)
            if (existing.exists() && existing.getString("salt") != salt) {
                return@runTransaction false
            }

            val fields = mapOf<String, Any>(
                "v" to 1L,
                "kdf" to "pbkdf2-hmac-sha256",
                "iterations" to iterations.toLong(),
                "salt" to salt,
                "ct" to ciphertext,
                "fingerprint" to fingerprint,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (!existing.exists()) {
                transaction.set(ref, fields + ("createdAt" to FieldValue.serverTimestamp()))
            } else {
                transaction.update(ref, fields)
            }
            true
        }.await()
    }

    private companion object {
        const val TAG = "QEVIN_E2EE"
    }
}