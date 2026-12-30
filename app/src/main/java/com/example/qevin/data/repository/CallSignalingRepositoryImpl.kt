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
import com.example.qevin.domain.repository.IceData
import com.google.firebase.firestore.DocumentChange
import com.example.qevin.data.remote.model.CallHistoryDocument
import com.example.qevin.domain.model.CallDirection
import com.example.qevin.domain.model.CallStatus
import com.example.qevin.domain.model.CallType
import com.example.qevin.domain.model.ConversationIds
import com.google.firebase.firestore.Transaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import com.example.qevin.domain.repository.CallNotRingingException
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onStart
import com.example.qevin.domain.repository.CallRestart
class CallSignalingRepositoryImpl @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val database: FirebaseDatabase
) : CallSignalingRepository {

    private val calls = firestore.collection("calls")

    // Transactions fail when offline, so no stale call is queued for later.
    override suspend fun start(callerId: String, calleeId: String, offer: String,video: Boolean): String {
        val ref = calls.document()
        firestore.runTransaction { transaction ->

            transaction.set(
                firestore.collection("callLimits").document(callerId),
                mapOf("lastAt" to FieldValue.serverTimestamp())
            )

            transaction.set(
                ref,
                mapOf(
                    "callerId" to callerId,
                    "calleeId" to calleeId,
                    "status" to "ringing",
                    "offer" to offer,
                    "video" to video,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            Unit
        }.await()
        return ref.id
    }

    override suspend fun accept(callId: String, answer: String) {
        val ref = calls.document(callId)
        val accepted = firestore.runTransaction { transaction ->
            if (transaction.get(ref).getString("status") != "ringing") {
                return@runTransaction false
            }
            transaction.update(
                ref,
                mapOf(
                    "status" to "accepted",
                    "answer" to answer,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            true
        }.await()

        if (!accepted) throw CallNotRingingException()
    }

    override suspend fun addCandidate(callId: String, senderId: String, ice: IceData) {
        calls.document(callId).collection("candidates").add(
            mapOf(
                "senderId" to senderId,
                "candidate" to ice.candidate,
                "sdpMid" to ice.sdpMid,
                "sdpMLineIndex" to ice.sdpMLineIndex
            )
        ).await()
    }

    override fun observeCandidates(callId: String, myUid: String): Flow<IceData> = callbackFlow {
        val listener = calls.document(callId).collection("candidates")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                snapshot?.documentChanges.orEmpty()
                    .filter { it.type == DocumentChange.Type.ADDED }
                    .map { it.document }
                    .filter { it.getString("senderId") != myUid }
                    .forEach { doc ->
                        val candidate = doc.getString("candidate") ?: return@forEach
                        val mid = doc.getString("sdpMid") ?: return@forEach
                        val index = doc.getLong("sdpMLineIndex") ?: return@forEach
                        trySend(IceData(candidate, mid, index.toInt()))
                    }
            }
        awaitClose { listener.remove() }
    }

    override suspend fun setStatus(callId: String, status: String) {
        val ref = calls.document(callId)
        val finishing = status == "ended" || status == "declined"

        val cleanUp = firestore.runTransaction { transaction ->
            val call = transaction.get(ref)
            val current = call.getString("status")
            if (status == "declined" && current == "accepted") return@runTransaction false
            // Already finished by the other phone: nothing to change.
            if (current != "ringing" && current != "accepted") return@runTransaction true

            val changes = mutableMapOf<String, Any>(
                "status" to status,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (finishing) {
                changes["offer"] = FieldValue.delete()
                changes["answer"] = FieldValue.delete()
            }
            transaction.update(ref, changes)
            if (finishing) writeHistory(transaction, call, status)
            true
        }.await()

        if (finishing && cleanUp) deleteCandidates(callId)
    }

    private fun writeHistory(transaction: Transaction, call: DocumentSnapshot, status: String) {
        val callerId = call.getString("callerId") ?: return
        val calleeId = call.getString("calleeId") ?: return
        val answered = call.getString("status") == "accepted"
        // For answered calls, the last update was the answer.
        val startedAt = call.getTimestamp(if (answered) "updatedAt" else "createdAt") ?: return

        val result = when {
            answered -> CallStatus.COMPLETED
            status == "declined" -> CallStatus.REJECTED
            else -> CallStatus.MISSED
        }

        listOf(callerId, calleeId).forEach { owner ->
            val direction =
                if (owner == callerId) CallDirection.OUTGOING else CallDirection.INCOMING

            val record = firestore
                .collection(CallHistoryDocument.USERS_COLLECTION)
                .document(owner)
                .collection(CallHistoryDocument.COLLECTION)
                .document(call.id)

            transaction.set(
                record,
                mapOf(
                    "callType" to if (call.getBoolean("video") == true) {
                        CallType.VIDEO.value
                    } else {
                        CallType.AUDIO.value
                    },
                    "direction" to direction.value,
                    "status" to result.value,
                    "participants" to listOf(callerId, calleeId),
                    "conversationId" to ConversationIds.direct(callerId, calleeId),
                    CallHistoryDocument.FIELD_STARTED_AT to startedAt,
                    "endedAt" to FieldValue.serverTimestamp(),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
        }
    }

    // Best effort: the call has already ended if this fails.
    private suspend fun deleteCandidates(callId: String) {
        try {
            val found = calls.document(callId).collection("candidates").get().await()
            found.documents.chunked(400).forEach { chunk ->
                val batch = firestore.batch()
                chunk.forEach { batch.delete(it.reference) }
                batch.commit().await()
                restartRef(callId).delete().await()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("QEVIN_CALL", "Cleanup failed: ${e.javaClass.simpleName}")
        }
    }

    override fun observe(callId: String): Flow<CallSession?> = callbackFlow {
        val listener = calls.document(callId).addSnapshotListener { snapshot, error ->
            if (error != null) close(error)
            else trySend(snapshot?.let(::parse))
        }
        awaitClose { listener.remove() }
    }

    @Volatile
    private var clockOffset = 0L

    override fun serverNow(): Long = System.currentTimeMillis() + clockOffset

    private fun observeClockOffset(): Flow<Long> = callbackFlow {
        val ref = database.getReference(".info/serverTimeOffset")
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val offset = snapshot.getValue(Long::class.java) ?: return
                clockOffset = offset
                trySend(offset)
            }

            override fun onCancelled(error: DatabaseError) = Unit
        }
        ref.addValueEventListener(listener)
        awaitClose { ref.removeEventListener(listener) }
    }

    private fun observeRinging(uid: String): Flow<List<CallSession>> = callbackFlow {
        val listener = calls
            .whereEqualTo("calleeId", uid)
            .whereEqualTo("status", "ringing")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                trySend(snapshot?.documents.orEmpty().mapNotNull(::parse))
            }
        awaitClose { listener.remove() }
    }

    // Checked again when the clock offset arrives.
    override fun observeIncoming(uid: String): Flow<CallSession?> =
        combine(
            observeRinging(uid),
            observeClockOffset().onStart { emit(clockOffset) }
        ) { found, _ ->
            val oldest = serverNow() - 90_000L
            found.filter { it.createdAt > oldest }.maxByOrNull { it.createdAt }
        }.distinctUntilChanged()
    //-----------
    // Outlives the call ViewModel.
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun finishInBackground(callId: String) {
        cleanupScope.launch {
            try {
                setStatus(callId, "ended")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("QEVIN_CALL", "Finish failed: ${e.javaClass.simpleName}")
            }
        }
    }

    //------------
    private fun restartRef(callId: String) =
        calls.document(callId).collection("restart").document("current")

    override suspend fun offerRestart(callId: String, offer: String): Int {
        val ref = restartRef(callId)
        return firestore.runTransaction { transaction ->
            val attempt = (transaction.get(ref).getLong("attempt") ?: 0L) + 1
            // Replaces the whole document, which removes the old answer.
            transaction.set(ref, mapOf("attempt" to attempt, "offer" to offer))
            attempt
        }.await().toInt()
    }

    override suspend fun answerRestart(callId: String, attempt: Int, answer: String) {
        val ref = restartRef(callId)
        firestore.runTransaction { transaction ->
            val current = transaction.get(ref)
            // A newer offer may have replaced the one being answered.
            if (current.getLong("attempt") == attempt.toLong() && !current.contains("answer")) {
                transaction.update(ref, "answer", answer)
            }
            Unit
        }.await()
    }

    override fun observeRestart(callId: String): Flow<CallRestart?> = callbackFlow {
        val listener = restartRef(callId).addSnapshotListener { snapshot, error ->
            if (error != null) {
                close(error)
                return@addSnapshotListener
            }
            val attempt = snapshot?.getLong("attempt")
            val offer = snapshot?.getString("offer")
            trySend(
                if (attempt == null || offer == null) null
                else CallRestart(attempt.toInt(), offer, snapshot.getString("answer"))
            )
        }
        awaitClose { listener.remove() }
    }
    //******************

    private fun parse(document: DocumentSnapshot): CallSession? {
        val callerId = document.getString("callerId") ?: return null
        val calleeId = document.getString("calleeId") ?: return null
        val status = document.getString("status") ?: return null
        val createdAt = document.getTimestamp(
            "createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        ) ?: return null

        return CallSession(
            document.id, callerId, calleeId, status, createdAt.toDate().time,
            document.getString("offer"), document.getString("answer"),
            document.getBoolean("video") == true
        )
    }
}