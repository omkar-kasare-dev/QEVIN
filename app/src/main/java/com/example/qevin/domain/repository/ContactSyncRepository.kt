package com.example.qevin.domain.repository

import com.example.qevin.domain.model.DeviceContact
import com.example.qevin.domain.model.ParticipantProfile

interface ContactSyncRepository {

    /** Reads the phone's contacts. Requires READ_CONTACTS to be granted. */
    suspend fun readDeviceContacts(): Result<List<DeviceContact>>

    /**
     * Finds which of the given international numbers belong to registered
     * users. Returns phone number -> profile. [currentUid] is excluded.
     * Fails if any lookup fails, so a partial list is never shown as final.
     */
    suspend fun findRegistered(
        phoneNumbers: Collection<String>,
        currentUid: String
    ): Result<Map<String, ParticipantProfile>>

    suspend fun publishMyContact(uid: String): Result<Unit>
}