package com.example.qevin.data.outbox

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface OutboxWorkerEntryPoint {
    fun outboxProcessor(): OutboxProcessor
}

/** Sends queued messages in the background. Runs only with a connection. */
class OutboxWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val processor = EntryPointAccessors
            .fromApplication(applicationContext, OutboxWorkerEntryPoint::class.java)
            .outboxProcessor()

        // Repeat while passes still send something, so a message saved while
        // a pass was running is not left behind.
        var passes = 0
        while (passes < MAX_PASSES) {
            passes++
            if (!processor.sendPending()) break
        }

        // Anything still queued (offline, transient error) tries again later,
        // with exponential backoff.
        return if (processor.hasQueued()) Result.retry() else Result.success()
    }

    private companion object {
        const val MAX_PASSES = 20
    }
}