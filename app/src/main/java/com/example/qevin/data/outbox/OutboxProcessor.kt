package com.example.qevin.data.outbox

import android.util.Log
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.MessageRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sends queued messages in order, retrying transient failures with backoff.
 * Lives as long as the app process. Call [start] from any screen; repeated
 * calls are ignored.
 */
@Singleton
class OutboxProcessor @Inject constructor(
    private val dao: OutboxDao,
    private val messageRepository: MessageRepository,
    private val authRepository: AuthRepository,
    private val networkMonitor: NetworkMonitor
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)

    // Conflated: many requests while busy collapse into one more pass.
    private val kicks = Channel<Unit>(Channel.CONFLATED)

    private var retryJob: Job? = null
    private var failures = 0

    fun start() {
        if (!started.compareAndSet(false, true)) return

        // The single worker. Passes never overlap, so order is kept.
        scope.launch {
            for (ignored in kicks) {
                try {
                    drain()
                } catch (exception: Exception) {
                    Log.e(TAG, "Outbox pass failed", exception)
                }
            }
        }

        // A different (or first) user signed in.
        scope.launch {
            authRepository.currentUser
                .map { it?.id }
                .distinctUntilChanged()
                .collect { kick() }
        }

        // The connection came back.
        scope.launch {
            networkMonitor.isOnline.collect { online -> if (online) kick() }
        }
    }

    /** Asks for a sending pass soon. Safe to call from anywhere. */
    fun kick() {
        kicks.trySend(Unit)
    }

    private suspend fun drain() {
        val uid = authRepository.currentUser.first()?.id ?: return

        // Housekeeping: confirmed messages no longer need a local copy.
        dao.purgeSent(System.currentTimeMillis() - SENT_KEEP_MS)

        if (!networkMonitor.isOnline.value) return

        val blockedConversations = HashSet<String>()
        var needsRetry = false

        for (message in dao.getQueued(uid)) {
            // Keep order: if an earlier message in this chat hit a network
            // problem, later ones wait for it.
            if (message.conversationId in blockedConversations) continue

            messageRepository
                .sendTextMessage(
                    conversationId = message.conversationId,
                    senderUid = uid,
                    text = message.text,
                    messageId = message.localId
                )
                .onSuccess {
                    failures = 0
                    dao.markSent(message.localId, System.currentTimeMillis())
                }
                .onFailure { error ->
                    if (isTransient(error)) {
                        Log.w(TAG, "Send will be retried: ${error.message}")
                        blockedConversations += message.conversationId
                        needsRetry = true
                    } else {
                        Log.e(TAG, "Send rejected", error)
                        dao.markFailed(message.localId)
                    }
                }
        }

        if (needsRetry) scheduleRetry()
    }

    private fun scheduleRetry() {
        if (retryJob?.isActive == true) return

        val wait = BACKOFF_MS[failures.coerceAtMost(BACKOFF_MS.lastIndex)]
        failures++

        retryJob = scope.launch {
            delay(wait)
            kick()
        }
    }

    /** Problems that usually disappear by themselves. */
    private fun isTransient(error: Throwable): Boolean =
        when ((error as? FirebaseFirestoreException)?.code) {
            FirebaseFirestoreException.Code.UNAVAILABLE,
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
            FirebaseFirestoreException.Code.ABORTED,
            FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED,
            FirebaseFirestoreException.Code.INTERNAL,
            FirebaseFirestoreException.Code.CANCELLED -> true

            null -> error is IOException
            else -> false
        }

    private companion object {
        const val TAG = "QEVIN_OUTBOX"
        const val SENT_KEEP_MS = 30_000L
        val BACKOFF_MS = longArrayOf(3_000L, 10_000L, 30_000L, 60_000L)
    }
}