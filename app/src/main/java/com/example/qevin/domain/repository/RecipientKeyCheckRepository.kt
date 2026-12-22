package com.example.qevin.domain.repository

enum class RecipientKeyStatus { AVAILABLE, MISSING, INVALID, UNKNOWN }

interface RecipientKeyCheckRepository {
    /** Reads the person's published key from the server. UNKNOWN when it can't be checked. */
    suspend fun check(uid: String): RecipientKeyStatus
}