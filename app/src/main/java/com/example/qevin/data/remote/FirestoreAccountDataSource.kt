package com.example.qevin.data.remote

import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FirestoreAccountDataSource @Inject constructor(
    private val firestore: FirebaseFirestore
) {

    /** Groups the user is in, read from the server. Fails when offline. */
    suspend fun groupIdsOf(uid: String): List<String> {
        require(uid.isNotBlank()) { "User ID cannot be empty." }
        return firestore.collection("conversations")
            .whereArrayContains("participants", uid)
            .get(Source.SERVER)
            .await()
            .documents
            .filter { it.getString("type") == "group" }
            .map { it.id }
    }

    /** Deletes the user's online data. The profile goes last. Safe to repeat. */
    suspend fun deleteUserData(uid: String) {
        require(uid.isNotBlank()) { "User ID cannot be empty." }
        val user = firestore.collection("users").document(uid)
        deleteCalls(uid)
        val account = user.collection("private").document("account")
        val phone = account.get(Source.SERVER).await().getString("phoneNumber")
        if (phone != null) {
            val entry = firestore.collection("phoneIndex").document(phone)
            if (entry.get(Source.SERVER).await().getString("uid") == uid) {
                deleteAll(listOf(entry))
            }
        }
        deleteAll(listOf(account))
        deleteAll(user.collection("blocks").get(Source.SERVER).await().documents.map { it.reference })
        deleteAll(user.collection("callHistory").get(Source.SERVER).await().documents.map { it.reference })
        deleteAll(listOf(user.collection("keys").document("backup")))
        deleteAll(listOf(user.collection("keys").document("current")))
        deleteAll(
            firestore.collection("usernames").whereEqualTo("uid", uid)
                .get(Source.SERVER).await().documents.map { it.reference }
        )
        deleteAll(listOf(user))
    }

    // Transactions fail when offline instead of queueing a delete for later.
    private suspend fun deleteAll(references: List<DocumentReference>) {
        references.chunked(BATCH_SIZE).forEach { chunk ->
            firestore.runTransaction { transaction ->
                chunk.forEach { transaction.delete(it) }
                true
            }.await()
        }
    }

    // Candidates go first: the rules need the parent call to still exist.
    private suspend fun deleteCalls(uid: String) {
        val calls = firestore.collection("calls")

        listOf("callerId", "calleeId").forEach { field ->
            val found = calls.whereEqualTo(field, uid)
                .get(Source.SERVER)
                .await()
                .documents

            found.forEach { call ->
                val candidates = call.reference.collection("candidates")
                    .get(Source.SERVER)
                    .await()
                    .documents
                    .map { it.reference }
                deleteAll(candidates)
            }

            deleteAll(found.map { it.reference })
        }
    }

    private companion object {
        const val BATCH_SIZE = 400
    }
}