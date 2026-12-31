package com.example.qevin.data.repository

import android.util.Log
import com.example.qevin.domain.repository.TypingRepository
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformLatest
import javax.inject.Inject
import javax.inject.Singleton
import com.example.qevin.core.logging.logSafely
@Singleton
class RealtimeTypingRepository @Inject constructor(
    private val database: FirebaseDatabase
) : TypingRepository {

    private fun conversationRef(conversationId: String) =
        database.getReference(TYPING_PATH).child(conversationId)

    override fun setTyping(conversationId: String, uid: String, typing: Boolean) {
        try {
            val myRef = conversationRef(conversationId).child(uid)
            if (typing) {
                // Registered before the write, so a dropped connection cannot
                // leave "typing" behind.
                myRef.onDisconnect().removeValue()
                myRef.setValue(ServerValue.TIMESTAMP)
            } else {
                myRef.removeValue()
            }
        } catch (e: Exception) {
            // For example, an ID with characters Realtime Database forbids.
            logSafely(TAG, "Typing write skipped", e)
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeTyping(conversationId: String, myUid: String): Flow<Set<String>> =
        callbackFlow {
            val ref = conversationRef(conversationId)
            val listener = object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    trySend(
                        snapshot.children
                            .mapNotNull { it.key }
                            .filter { it != myUid }
                            .toSet()
                    )
                }

                override fun onCancelled(error: DatabaseError) {
                    Log.w(TAG, "Typing read cancelled: ${error.code}")
                    trySend(emptySet())
                }
            }
            ref.addValueEventListener(listener)
            awaitClose { ref.removeEventListener(listener) }
        }
            // Every refresh from the sender produces a snapshot and restarts
            // this timer. No refresh for STALE_MS means the sender is gone.
            .transformLatest { uids ->
                emit(uids)
                if (uids.isNotEmpty()) {
                    delay(STALE_MS)
                    emit(emptySet())
                }
            }
            .distinctUntilChanged()
            .onStart { emit(emptySet()) }
            .catch {
                logSafely(TAG, "Typing observation failed", it)
                emit(emptySet())
            }

    private companion object {
        const val TAG = "QEVIN_TYPING"
        const val TYPING_PATH = "typing"
        const val STALE_MS = 8_000L
    }
}