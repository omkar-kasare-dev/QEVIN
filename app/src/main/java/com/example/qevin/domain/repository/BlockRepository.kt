package com.example.qevin.domain.repository

import kotlinx.coroutines.flow.Flow

interface BlockRepository {
    /** People you blocked. The flow throws on Firestore errors; use .catch. */
    fun observeBlocked(uid: String): Flow<Set<String>>

    /** Needs a connection. Blocking someone already blocked does nothing. */
    suspend fun block(myUid: String, otherUid: String): Result<Unit>

    /** Needs a connection. */
    suspend fun unblock(myUid: String, otherUid: String): Result<Unit>
}