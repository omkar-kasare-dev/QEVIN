package com.example.qevin.data.remote

import android.util.Log
import com.example.qevin.data.remote.model.PublicKeyDocument
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FirestorePublicKeyDataSource @Inject constructor(
    private val firestore: FirebaseFirestore
) {

    private fun reference(uid: String): DocumentReference {
        require(uid.isNotBlank()) { "User ID cannot be empty." }
        return firestore.collection("users").document(uid)
            .collection(PublicKeyDocument.COLLECTION)
            .document(PublicKeyDocument.CURRENT_ID)
    }

    /**
     * The published key, read from the SERVER (never the cache). Null when the
     * account has none. A document that exists but cannot be parsed comes back
     * with blank fields, so it is treated as "a different key", not as "none".
     */
    suspend fun fetch(uid: String): PublicKeyDocument? {
        val snapshot = reference(uid).get(Source.SERVER).await()
        if (!snapshot.exists()) return null
        return try {
            snapshot.toObject(PublicKeyDocument::class.java) ?: PublicKeyDocument()
        } catch (exception: RuntimeException) {
            Log.w(TAG, "Published key document is malformed")
            PublicKeyDocument()
        }
    }

    /** Creates generation 1. Returns false, writing nothing, if one already exists. */
    suspend fun createIfAbsent(
        uid: String,
        publicKeyset: String,
        fingerprint: String
    ): Boolean {
        val ref = reference(uid)
        return firestore.runTransaction { transaction ->
            if (transaction.get(ref).exists()) {
                return@runTransaction false
            }
            transaction.set(
                ref,
                mapOf(
                    "publicKeyset" to publicKeyset,
                    "fingerprint" to fingerprint,
                    "algorithm" to PublicKeyDocument.ALGORITHM,
                    "generation" to 1L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            true
        }.await()
    }

    /** Replaces the published key (generation + 1), or creates it if missing. Returns the generation. */
    suspend fun replace(
        uid: String,
        publicKeyset: String,
        fingerprint: String
    ): Long {
        val ref = reference(uid)
        return firestore.runTransaction { transaction ->
            val existing = transaction.get(ref)

            if (!existing.exists()) {
                transaction.set(
                    ref,
                    mapOf(
                        "publicKeyset" to publicKeyset,
                        "fingerprint" to fingerprint,
                        "algorithm" to PublicKeyDocument.ALGORITHM,
                        "generation" to 1L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                return@runTransaction 1L
            }

            val next = (existing.getLong("generation") ?: 0L) + 1L
            transaction.update(
                ref,
                mapOf(
                    "publicKeyset" to publicKeyset,
                    "fingerprint" to fingerprint,
                    "algorithm" to PublicKeyDocument.ALGORITHM,
                    "generation" to next,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            next
        }.await()
    }

    private companion object {
        const val TAG = "QEVIN_E2EE"
    }
}