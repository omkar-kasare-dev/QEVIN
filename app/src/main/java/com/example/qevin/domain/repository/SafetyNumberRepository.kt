package com.example.qevin.domain.repository

import com.example.qevin.domain.model.SafetyNumberResult

interface SafetyNumberRepository {
    /** Reads both current keys from the server and works out the number. Needs a connection. */
    suspend fun load(myUid: String, otherUid: String): SafetyNumberResult

    /** Call only after the user confirmed that [digits] (as shown) match the other phone. */
    suspend fun markVerified(myUid: String, otherUid: String, digits: String)

    suspend fun clearVerified(myUid: String, otherUid: String)

    /** Removes every mark this user made on this device (sign-out). */
    suspend fun clearAllVerified(myUid: String)
}