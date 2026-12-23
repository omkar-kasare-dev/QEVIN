package com.example.qevin.data.remote

import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FirestoreBlockDataSource @Inject constructor(
    private val firestore: FirebaseFirestore
) {

    private fun blocks(uid: String): CollectionReference {
        require(uid.isNotBlank()) { "User ID cannot be empty." }
        return firestore.collection("users").document(uid).collection("blocks")
    }

    fun observeBlocked(uid: String): Flow<Set<String>> = callbackFlow {
        val registration = blocks(uid).addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
                return@addSnapshotListener
            }
            if (snapshot != null) {
                trySend(snapshot.documents.map { it.id }.toSet())
            }
        }
        awaitClose { registration.remove() }
    }

    // Transactions fail when offline instead of waiting forever.
    suspend fun block(myUid: String, otherUid: String) {
        require(otherUid.isNotBlank() && otherUid != myUid) { "Invalid user." }
        val ref = blocks(myUid).document(otherUid)
        firestore.runTransaction { transaction ->
            if (!transaction.get(ref).exists()) {
                transaction.set(
                    ref,
                    mapOf(
                        "blockedUid" to otherUid,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            true
        }.await()
    }

    suspend fun unblock(myUid: String, otherUid: String) {
        require(otherUid.isNotBlank()) { "Invalid user." }
        val ref = blocks(myUid).document(otherUid)
        firestore.runTransaction { transaction ->
            transaction.delete(ref)
            true
        }.await()
    }
}