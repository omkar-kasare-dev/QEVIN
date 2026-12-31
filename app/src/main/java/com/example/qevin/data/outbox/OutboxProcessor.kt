package com.example.qevin.data.outbox

import android.util.Log
import com.example.qevin.domain.crypto.LocalTextProtector
import com.example.qevin.domain.crypto.LocalTextResult
import com.example.qevin.domain.repository.AuthRepository
import com.example.qevin.domain.repository.MessageRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import com.example.qevin.domain.crypto.MembersWithoutKeysException
import com.example.qevin.domain.crypto.RecipientKeyInvalidException
import com.example.qevin.domain.crypto.RecipientKeyMissingException
import com.example.qevin.domain.crypto.UnsupportedConversationException
import com.example.qevin.domain.model.OutboxFailureReason
import com.example.qevin.core.logging.logSafely
/**
 * Sends queued messages in order, retrying transient failures with backoff.
 * Lives as long as the app process. Call [start] from any screen; repeated
 * calls are ignored. [OutboxWorker] uses the same [sendPending], so the app
 * and the background job never send at the same time.
 */
@Singleton
class OutboxProcessor @Inject constructor(
    private val dao: OutboxDao,
    private val messageRepository: MessageRepository,
    private val authRepository: AuthRepository,
    private val networkMonitor: NetworkMonitor,
    private val scheduler: OutboxScheduler,
    private val textProtector: LocalTextProtector
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val started = AtomicBoolean(false)

    // Conflated: many requests while busy collapse into one more pass.
    private val kicks = Channel<Unit>(Channel.CONFLATED)

    // Only one pass at a time, whether it comes from the app or the worker.
    private val passMutex = Mutex()

    private var retryJob: Job? = null
    private var failures = 0

    fun start() {
        if (!started.compareAndSet(false, true)) return

        // One-time: encrypt rows written before the outbox text was protected.
        scope.launch {
            try {
                protectLegacyRows()
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w(TAG, "Legacy row protection failed: ${exception.javaClass.simpleName}")
            }
        }

        // The single in-app worker.
        scope.launch {
            for (ignored in kicks) {
                try {
                    sendPending()
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    logSafely(TAG, "Outbox pass failed", exception)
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

    /** True when the signed-in user still has messages waiting to be sent. */
    suspend fun hasQueued(): Boolean {
        val uid = authRepository.currentUser.first()?.id ?: return false
        return dao.getQueued(uid).isNotEmpty()
    }

    /**
     * One sending pass over the signed-in user's queue, oldest first.
     * Returns true when at least one message reached the server.
     */
    suspend fun sendPending(): Boolean = passMutex.withLock {
        val uid = authRepository.currentUser.first()?.id ?: return@withLock false

        // Housekeeping: confirmed messages no longer need a local copy.
        dao.purgeSent(System.currentTimeMillis() - SENT_KEEP_MS)

        if (!networkMonitor.isOnline.value) return@withLock false

        var sentAny = false
        var needsRetry = false
        val blockedConversations = HashSet<String>()

        for (message in dao.getQueued(uid)) {
            // Keep order: if an earlier message in this chat hit a network
            // problem, later ones wait for it.
            if (message.conversationId in blockedConversations) continue

            val text = when (
                val revealed = textProtector.reveal(message.text, OutboxBinding.of(message))
            ) {
                is LocalTextResult.Revealed -> revealed.text
                LocalTextResult.Unrecoverable -> {
                    // Corrupt or its key is gone: a retry cannot fix it.
                    Log.e(TAG, "Queued message cannot be read; marking failed")
                    dao.markFailed(message.localId, OutboxFailureReason.UNREADABLE_LOCALLY.name)
                    continue
                }
                LocalTextResult.Unavailable -> {
                    // The local key is busy right now. Keep order and try later.
                    blockedConversations += message.conversationId
                    needsRetry = true
                    continue
                }
            }

            messageRepository
                .sendTextMessage(
                    conversationId = message.conversationId,
                    senderUid = uid,
                    text = text,
                    messageId = message.localId
                )
                .onSuccess {
                    failures = 0
                    sentAny = true
                    dao.markSent(message.localId, System.currentTimeMillis())
                }
                .onFailure { error ->
                    if (isTransient(error)) {
                        logSafely(TAG, "Send will be retried", error)
                        blockedConversations += message.conversationId
                        needsRetry = true
                    } else {
                        logSafely(TAG, "Send rejected", error)
                        dao.markFailed(message.localId, failureReasonOf(error).name)
                    }
                }
        }

        if (needsRetry) {
            // Retry soon while the app is alive, and make sure Android still
            // tries if the process is killed in the meantime.
            scheduleRetry()
            scheduler.schedule()
        }

        sentAny
    }

    /** Encrypts any row that still holds plaintext. Does nothing when there are none. */
    private suspend fun protectLegacyRows() {
        for (row in dao.getLegacyRows()) {
            val protectedText = textProtector.protect(row.text, OutboxBinding.of(row))
            dao.replaceLegacyText(row.localId, protectedText)
        }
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



    /** Why a message was rejected for good. Shown to the user, so it names no content. */
    private fun failureReasonOf(error: Throwable): OutboxFailureReason = when {
        error is RecipientKeyMissingException -> OutboxFailureReason.RECIPIENT_NO_KEY
        error is MembersWithoutKeysException -> OutboxFailureReason.MEMBERS_NO_KEY
        error is RecipientKeyInvalidException -> OutboxFailureReason.RECIPIENT_KEY_INVALID
        error is UnsupportedConversationException -> OutboxFailureReason.UNSUPPORTED
        (error as? FirebaseFirestoreException)?.code ==
                FirebaseFirestoreException.Code.PERMISSION_DENIED -> OutboxFailureReason.NOT_ALLOWED
        else -> OutboxFailureReason.UNKNOWN
    }

    private companion object {
        const val TAG = "QEVIN_OUTBOX"
        const val SENT_KEEP_MS = 30_000L
        val BACKOFF_MS = longArrayOf(3_000L, 10_000L, 30_000L, 60_000L)
    }
}