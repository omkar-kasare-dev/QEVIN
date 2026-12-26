package com.example.qevin.data.repository

import com.example.qevin.domain.repository.CallSession
import com.example.qevin.domain.repository.CallSignalingRepository
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

class CallSignalingRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore
) : CallSignalingRepository {

    private val calls = firestore.collection("calls")

    // Transactions fail when offline, so no stale call is queued for later.
    override suspend fun start(callerId: String, calleeId: String): String {
        val ref = calls.document()
        firestore.runTransaction { transaction ->
            transaction.set(
                ref,
                mapOf(
                    "callerId" to callerId,
                    "calleeId" to calleeId,
                    "status" to "ringing",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            Unit
        }.await()
        return ref.id
    }

    override suspend fun setStatus(callId: String, status: String) {
        firestore.runTransaction { transaction ->
            transaction.update(
                calls.document(callId),
                mapOf("status" to status, "updatedAt" to FieldValue.serverTimestamp())
            )
            Unit
        }.await()
    }

    override fun observe(callId: String): Flow<CallSession?> = callbackFlow {
        val listener = calls.document(callId).addSnapshotListener { snapshot, error ->
            if (error != null) close(error)
            else trySend(snapshot?.let(::parse))
        }
        awaitClose { listener.remove() }
    }

    override fun observeIncoming(uid: String): Flow<CallSession?> = callbackFlow {
        val listener = calls
            .whereEqualTo("calleeId", uid)
            .whereEqualTo("status", "ringing")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val oldest = System.currentTimeMillis() - 90_000L
                trySend(
                    snapshot?.documents.orEmpty()
                        .mapNotNull(::parse)
                        .filter { it.createdAt > oldest }
                        .maxByOrNull { it.createdAt }
                )
            }
        awaitClose { listener.remove() }
    }

    private fun parse(document: DocumentSnapshot): CallSession? {
        val callerId = document.getString("callerId") ?: return null
        val calleeId = document.getString("calleeId") ?: return null
        val status = document.getString("status") ?: return null
        val createdAt = document.getTimestamp(
            "createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        ) ?: return null

        return CallSession(document.id, callerId, calleeId, status, createdAt.toDate().time)
    }
}