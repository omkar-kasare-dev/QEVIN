package com.example.qevin.data.repository

import android.os.SystemClock
import com.example.qevin.data.remote.FirestorePublicKeyDataSource
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

sealed interface KeyLookup {
    class Found(val bytes: ByteArray) : KeyLookup
    data object Missing : KeyLookup
    data object Invalid : KeyLookup
}

/**
 * Looks up other users' published public keys from the server. Found keys are
 * cached in memory; [lookup] says how old a cached key may be (0 = always read
 * the server). Missing or invalid keys are never cached. Public data only.
 */
@Singleton
class PublicKeyDirectory @Inject constructor(
    private val remote: FirestorePublicKeyDataSource
) {

    private class Cached(val bytes: ByteArray, val at: Long)

    private val cache = ConcurrentHashMap<String, Cached>()
    private val gate = Semaphore(PARALLEL_READS)

    suspend fun lookup(uids: Collection<String>, maxAgeMs: Long): Map<String, KeyLookup> =
        coroutineScope {
            uids.filter { it.isNotBlank() }
                .distinct()
                .map { uid -> async { uid to lookupOne(uid, maxAgeMs) } }
                .awaitAll()
                .toMap()
        }

    private suspend fun lookupOne(uid: String, maxAgeMs: Long): KeyLookup {
        if (maxAgeMs > 0) {
            val cached = cache[uid]
            if (cached != null && SystemClock.elapsedRealtime() - cached.at <= maxAgeMs) {
                return KeyLookup.Found(cached.bytes)
            }
        }

        val document = gate.withPermit { remote.fetch(uid) }
            ?: return KeyLookup.Missing

        val bytes = try {
            Base64.getDecoder().decode(document.publicKeyset)
        } catch (exception: IllegalArgumentException) {
            cache.remove(uid)
            return KeyLookup.Invalid
        }
        if (bytes.isEmpty()) {
            cache.remove(uid)
            return KeyLookup.Invalid
        }

        cache[uid] = Cached(bytes, SystemClock.elapsedRealtime())
        return KeyLookup.Found(bytes)
    }

    fun clear() {
        cache.clear()
    }

    private companion object {
        const val PARALLEL_READS = 8
    }
}