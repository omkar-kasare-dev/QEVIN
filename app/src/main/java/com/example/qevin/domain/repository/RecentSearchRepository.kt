package com.example.qevin.domain.repository

import kotlinx.coroutines.flow.Flow

interface RecentSearchRepository {
    /** Newest first. Stored on this device only. */
    fun observe(uid: String): Flow<List<String>>

    suspend fun add(uid: String, term: String)

    suspend fun remove(uid: String, term: String)

    suspend fun clear(uid: String)
}