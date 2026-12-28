package com.example.qevin.data.repository

import com.example.qevin.data.remote.DeviceContactsDataSource
import com.example.qevin.data.remote.FirestorePhoneLookupDataSource
import com.example.qevin.domain.model.DeviceContact
import com.example.qevin.domain.model.ParticipantProfile
import com.example.qevin.domain.repository.ContactSyncRepository
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ContactSyncRepositoryImpl @Inject constructor(
    private val deviceContacts: DeviceContactsDataSource,
    private val phoneLookup: FirestorePhoneLookupDataSource
) : ContactSyncRepository {

    override suspend fun readDeviceContacts(): Result<List<DeviceContact>> =
        safeResult { deviceContacts.readContacts() }

    override suspend fun findRegistered(
        phoneNumbers: Collection<String>,
        currentUid: String
    ): Result<Map<String, ParticipantProfile>> =
        safeResult { phoneLookup.findRegistered(phoneNumbers, currentUid) }

    private suspend fun <T> safeResult(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Result.failure(exception)
        }


    override suspend fun publishMyContact(uid: String): Result<Unit> =
        safeResult { phoneLookup.publishMyContact(uid) }
}